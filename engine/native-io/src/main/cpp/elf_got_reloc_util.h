#pragma once

#include <cstddef>
#include <cstdint>
#include <elf.h>
#include <link.h>

namespace modlab::nativeio {

constexpr Elf64_Word kRelocAarch64Abs64 = 257;
constexpr Elf64_Word kRelocAarch64GlobDat = 1025;
constexpr Elf64_Word kRelocAarch64JumpSlot = 1026;

struct DynamicRelocInfo {
    const char* strtab = nullptr;
    const Elf64_Sym* symtab = nullptr;
    const Elf64_Rela* jmprel = nullptr;
    std::size_t jmprel_count = 0;
    const Elf64_Rela* rela = nullptr;
    std::size_t rela_count = 0;
    const std::uint8_t* android_rela = nullptr;
    std::size_t android_relasz = 0;
};

bool ShouldSkipLibrary(const char* path) noexcept;
std::uint64_t ComputeLibraryKey(const struct dl_phdr_info* info) noexcept;
bool ExtractDynamicRelocInfo(const struct dl_phdr_info* info, DynamicRelocInfo& out) noexcept;

/**
 * Returns true if [rela] is a hookable function pointer relocation (JUMP_SLOT, GLOB_DAT,
 * zero-addend ABS64, or non-zero-addend ABS64 targeting an undefined function/ifunc/notype symbol
 * used by obfuscated indirect-call tables). Outputs the signed addend to preserve on rewrite.
 */
bool IsHookableFunctionReloc(
    const Elf64_Rela& rela,
    const Elf64_Sym* symtab,
    std::int64_t& out_addend) noexcept;

}  // namespace modlab::nativeio
