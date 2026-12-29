#include "elf_got_reloc_util.h"

#include <string_view>

namespace modlab::nativeio {

namespace {

constexpr Elf64_Sxword kDtAndroidRela = 0x60000011;
constexpr Elf64_Sxword kDtAndroidRelaSz = 0x60000012;

bool MatchesLibraryName(std::string_view path, std::string_view soname) noexcept {
    if (path.size() < soname.size()) {
        return false;
    }
    if (path.compare(path.size() - soname.size(), soname.size(), soname) != 0) {
        return false;
    }
    return path.size() == soname.size() || path[path.size() - soname.size() - 1] == '/';
}

std::uintptr_t ResolveDynamicPtr(Elf64_Addr base, Elf64_Xword raw_ptr) noexcept {
    if (raw_ptr == 0) {
        return 0;
    }
    const auto addr = static_cast<std::uintptr_t>(raw_ptr);
    return addr >= static_cast<std::uintptr_t>(base) ? addr : static_cast<std::uintptr_t>(base) + addr;
}

}  // namespace

bool ShouldSkipLibrary(const char* path) noexcept {
    if (path == nullptr || path[0] == '\0') {
        return true;
    }
    const std::string_view view(path);
    if (view.find("linker64") != std::string_view::npos || view.find("[vdso]") != std::string_view::npos) {
        return true;
    }
    static constexpr std::string_view kSkippedLibs[] = {
        "libmodlab_io.so",
        "libmodlab_xposed.so",
        "libbytehook.so",
        "libshadowhook.so",
        "libshadowhook_nothing.so",
        "liblsplant.so",
        "libxdl.so",
        "libc.so",
        "libdl.so",
        "libm.so",
    };
    for (const auto& soname : kSkippedLibs) {
        if (MatchesLibraryName(view, soname)) {
            return true;
        }
    }
    return false;
}

std::uint64_t ComputeLibraryKey(const struct dl_phdr_info* info) noexcept {
    const auto base = static_cast<std::uint64_t>(info->dlpi_addr);
    const auto phdr = static_cast<std::uint64_t>(reinterpret_cast<std::uintptr_t>(info->dlpi_phdr));
    const auto phnum = static_cast<std::uint64_t>(info->dlpi_phnum);
    return base ^ (phdr * 0x9e3779b97f4a7c15ULL) ^ (phnum << 48);
}

bool ExtractDynamicRelocInfo(const struct dl_phdr_info* info, DynamicRelocInfo& out) noexcept {
    const Elf64_Dyn* dyn = nullptr;
    for (Elf64_Half i = 0; i < info->dlpi_phnum; ++i) {
        if (info->dlpi_phdr[i].p_type == PT_DYNAMIC) {
            dyn = reinterpret_cast<const Elf64_Dyn*>(info->dlpi_addr + info->dlpi_phdr[i].p_vaddr);
            break;
        }
    }
    if (dyn == nullptr) {
        return false;
    }

    std::size_t pltrelsz = 0;
    std::size_t relasz = 0;
    Elf64_Xword pltrel_type = DT_RELA;
    for (; dyn->d_tag != DT_NULL; ++dyn) {
        switch (dyn->d_tag) {
            case DT_STRTAB:
                out.strtab = reinterpret_cast<const char*>(ResolveDynamicPtr(info->dlpi_addr, dyn->d_un.d_ptr));
                break;
            case DT_SYMTAB:
                out.symtab = reinterpret_cast<const Elf64_Sym*>(ResolveDynamicPtr(info->dlpi_addr, dyn->d_un.d_ptr));
                break;
            case DT_JMPREL:
                out.jmprel = reinterpret_cast<const Elf64_Rela*>(ResolveDynamicPtr(info->dlpi_addr, dyn->d_un.d_ptr));
                break;
            case DT_PLTRELSZ:
                pltrelsz = static_cast<std::size_t>(dyn->d_un.d_val);
                break;
            case DT_PLTREL:
                pltrel_type = dyn->d_un.d_val;
                break;
            case DT_RELA:
                out.rela = reinterpret_cast<const Elf64_Rela*>(ResolveDynamicPtr(info->dlpi_addr, dyn->d_un.d_ptr));
                break;
            case DT_RELASZ:
                relasz = static_cast<std::size_t>(dyn->d_un.d_val);
                break;
            case kDtAndroidRela:
                out.android_rela = reinterpret_cast<const std::uint8_t*>(
                    ResolveDynamicPtr(info->dlpi_addr, dyn->d_un.d_ptr));
                break;
            case kDtAndroidRelaSz:
                out.android_relasz = static_cast<std::size_t>(dyn->d_un.d_val);
                break;
            default:
                break;
        }
    }

    if (out.strtab == nullptr || out.symtab == nullptr) {
        return false;
    }
    if (out.jmprel != nullptr && pltrel_type == DT_RELA) {
        out.jmprel_count = pltrelsz / sizeof(Elf64_Rela);
    }
    if (out.rela != nullptr) {
        out.rela_count = relasz / sizeof(Elf64_Rela);
    }
    return out.jmprel_count > 0 || out.rela_count > 0 || (out.android_rela != nullptr && out.android_relasz > 4U);
}

bool IsHookableFunctionReloc(
    const Elf64_Rela& rela,
    const Elf64_Sym* symtab,
    std::int64_t& out_addend) noexcept {
    const Elf64_Word sym_idx = ELF64_R_SYM(rela.r_info);
    if (sym_idx == 0) {
        return false;
    }
    const Elf64_Word type = ELF64_R_TYPE(rela.r_info);
    if (type == kRelocAarch64JumpSlot || type == kRelocAarch64GlobDat) {
        out_addend = 0;
        return true;
    }
    if (type != kRelocAarch64Abs64) {
        return false;
    }
    if (rela.r_addend == 0) {
        out_addend = 0;
        return true;
    }
    if (symtab == nullptr) {
        return false;
    }
    const Elf64_Sym& sym = symtab[sym_idx];
    const unsigned char sym_type = ELF64_ST_TYPE(sym.st_info);
    const bool is_undef_func_sym = sym.st_shndx == SHN_UNDEF &&
        (sym_type == STT_FUNC || sym_type == STT_NOTYPE || sym_type == STT_GNU_IFUNC);
    if (!is_undef_func_sym) {
        return false;
    }
    out_addend = static_cast<std::int64_t>(rela.r_addend);
    return true;
}

}  // namespace modlab::nativeio
