#include "elf_got_patcher.h"

#include "elf_android_rela.h"
#include "elf_got_reloc_util.h"
#include "proc_maps_protector.h"

#include <android/log.h>
#include <cstdint>
#include <cstring>
#include <elf.h>
#include <link.h>
#include <sys/mman.h>

namespace modlab::nativeio {

namespace {

constexpr const char* kLogTag = "ModLabElfGot";

struct RecordedPatch {
    void** slot;
    void* original_value;
    void* replacement;
    void* written_value;
};

struct IterateContext {
    const std::vector<GotHookEntry>* entries;
    std::vector<MemoryRegion>* regions;
    std::unordered_set<std::uint64_t>* seen_libraries;
    std::vector<RecordedPatch>* newly_patched;
    std::size_t page_size;
    bool only_new;
    LibraryFilterFn library_filter;
    GotPatchStats stats;
};

bool HasApplicableEntry(const char* library_path, const std::vector<GotHookEntry>& entries) noexcept {
    for (const auto& entry : entries) {
        if (entry.symbol_name == nullptr || entry.replacement == nullptr) {
            continue;
        }
        if (entry.library_filter == nullptr || entry.library_filter(library_path)) {
            return true;
        }
    }
    return false;
}

const GotHookEntry* FindMatchingEntry(
    const char* sym_name,
    const char* library_path,
    const std::vector<GotHookEntry>& entries) noexcept {
    if (sym_name == nullptr || sym_name[0] == '\0') {
        return nullptr;
    }
    for (const auto& entry : entries) {
        if (entry.symbol_name == nullptr || entry.replacement == nullptr) {
            continue;
        }
        if (entry.library_filter != nullptr && !entry.library_filter(library_path)) {
            continue;
        }
        if (std::strcmp(sym_name, entry.symbol_name) == 0) {
            return &entry;
        }
    }
    return nullptr;
}

int PatchRelaTable(
    Elf64_Addr base,
    const char* library_path,
    const Elf64_Rela* table,
    std::size_t count,
    const DynamicRelocInfo& reloc_info,
    IterateContext& ctx) noexcept {
    int patched = 0;
    for (std::size_t i = 0; i < count; ++i) {
        std::int64_t addend = 0;
        if (!IsHookableFunctionReloc(table[i], reloc_info.symtab, addend)) {
            continue;
        }
        const Elf64_Word sym_idx = ELF64_R_SYM(table[i].r_info);
        const char* sym_name = reloc_info.strtab + reloc_info.symtab[sym_idx].st_name;
        const GotHookEntry* match = FindMatchingEntry(sym_name, library_path, *ctx.entries);
        if (match == nullptr) {
            continue;
        }
        auto** slot = reinterpret_cast<void**>(base + table[i].r_offset);
        const auto addr = reinterpret_cast<std::uintptr_t>(slot);
        const MemoryRegion* region = FindMemoryRegion(*ctx.regions, addr, sizeof(void*));
        if (region == nullptr || (region->prot & PROT_READ) == 0) {
            continue;
        }
        const auto addend_u = static_cast<std::uint64_t>(addend);
        void* const target_val = reinterpret_cast<void*>(
            static_cast<std::uintptr_t>(reinterpret_cast<std::uintptr_t>(match->replacement) + addend_u));
        void* current_val = __atomic_load_n(slot, __ATOMIC_ACQUIRE);
        if (current_val == target_val) {
            continue;
        }
        if (match->captured_original != nullptr && current_val != nullptr) {
            void* const unshifted_original = reinterpret_cast<void*>(
                static_cast<std::uintptr_t>(reinterpret_cast<std::uintptr_t>(current_val) - addend_u));
            void* expected = nullptr;
            match->captured_original->compare_exchange_strong(
                expected, unshifted_original, std::memory_order_acq_rel, std::memory_order_acquire);
        }
        if (WriteSlotWithExactProtRestore(slot, target_val, ctx.page_size, *ctx.regions)) {
            try {
                ctx.newly_patched->push_back(RecordedPatch{slot, current_val, match->replacement, target_val});
            } catch (...) {
                // Slot is already patched; ignore tracking OOM.
            }
            ++patched;
        }
    }
    return patched;
}

int OnLoadedElf(struct dl_phdr_info* info, std::size_t /*size*/, void* data) {
    auto* ctx = static_cast<IterateContext*>(data);
    if (info == nullptr || ShouldSkipLibrary(info->dlpi_name)) {
        return 0;
    }
    if (ctx->library_filter != nullptr && !ctx->library_filter(info->dlpi_name)) {
        return 0;
    }
    if (!HasApplicableEntry(info->dlpi_name, *ctx->entries)) {
        return 0;
    }
    const std::uint64_t lib_key = ComputeLibraryKey(info);
    if (ctx->only_new && ctx->seen_libraries->find(lib_key) != ctx->seen_libraries->end()) {
        return 0;
    }
    try {
        ctx->seen_libraries->insert(lib_key);
    } catch (...) {
        // Proceed with patching even if cache insertion fails.
    }

    ctx->stats.libraries_scanned++;
    DynamicRelocInfo reloc_info;
    if (!ExtractDynamicRelocInfo(info, reloc_info)) {
        return 0;
    }
    // Snapshot /proc/self/maps while dl_iterate_phdr holds linker64's g_dl_mutex so concurrent dlopen RELRO
    // protection cannot race ahead of our permission lookup.
    if (ctx->regions->empty()) {
        *ctx->regions = ReadProcessMemoryMaps();
        if (ctx->regions->empty()) {
            return 0;
        }
    }
    int patched = 0;
    if (reloc_info.jmprel != nullptr && reloc_info.jmprel_count > 0) {
        patched += PatchRelaTable(
            info->dlpi_addr, info->dlpi_name, reloc_info.jmprel, reloc_info.jmprel_count, reloc_info, *ctx);
    }
    if (reloc_info.rela != nullptr && reloc_info.rela_count > 0) {
        patched += PatchRelaTable(
            info->dlpi_addr, info->dlpi_name, reloc_info.rela, reloc_info.rela_count, reloc_info, *ctx);
    }
    if (reloc_info.android_rela != nullptr && reloc_info.android_relasz > 4U) {
        std::vector<Elf64_Rela> unpacked;
        DecodeAndroidPackedRela(reloc_info.android_rela, reloc_info.android_relasz, unpacked);
        if (!unpacked.empty()) {
            patched += PatchRelaTable(
                info->dlpi_addr, info->dlpi_name, unpacked.data(), unpacked.size(), reloc_info, *ctx);
        }
    }
    if (patched > 0) {
        ctx->stats.libraries_patched++;
        ctx->stats.slots_patched += patched;
    }
    return 0;
}

}  // namespace

GotPatchStats ElfGotPatcher::PatchLoadedLibraries(
    const std::vector<GotHookEntry>& entries,
    LibraryFilterFn library_filter) noexcept {
    std::lock_guard<std::recursive_mutex> lock(mutex_);
    return PatchInternalLocked(entries, false, library_filter);
}

GotPatchStats ElfGotPatcher::PatchNewLibraries(
    const std::vector<GotHookEntry>& entries,
    LibraryFilterFn library_filter) noexcept {
    std::lock_guard<std::recursive_mutex> lock(mutex_);
    return PatchInternalLocked(entries, true, library_filter);
}

GotPatchStats ElfGotPatcher::PatchInternalLocked(
    const std::vector<GotHookEntry>& entries,
    bool only_new,
    LibraryFilterFn library_filter) noexcept {
    if (entries.empty()) {
        return {};
    }
    const std::size_t page_size = QuerySystemPageSize();
    std::vector<MemoryRegion> regions;
    std::vector<RecordedPatch> newly_patched;
    IterateContext ctx{&entries, &regions, &seen_libraries_, &newly_patched, page_size, only_new, library_filter, {}};
    dl_iterate_phdr(&OnLoadedElf, &ctx);

    try {
        patched_slots_.reserve(patched_slots_.size() + newly_patched.size());
        for (const auto& item : newly_patched) {
            patched_slots_.push_back(PatchedSlot{item.slot, item.original_value, item.replacement, item.written_value});
        }
    } catch (...) {
        // Ignore tracking reservation OOM.
    }

    if (ctx.stats.slots_patched > 0) {
        __android_log_print(
            ANDROID_LOG_INFO, kLogTag,
            "ElfGotPatcher(%s) patched %d slots across %d/%d libraries (pageSize=%zu)",
            only_new ? "incremental" : "full", ctx.stats.slots_patched,
            ctx.stats.libraries_patched, ctx.stats.libraries_scanned, page_size);
    }
    return ctx.stats;
}

int ElfGotPatcher::RestoreSlotsForReplacement(void* replacement) noexcept {
    if (replacement == nullptr) return 0;
    std::lock_guard<std::recursive_mutex> lock(mutex_);
    return RestoreMatchingLocked(replacement);
}

int ElfGotPatcher::RestoreAllSlots() noexcept {
    std::lock_guard<std::recursive_mutex> lock(mutex_);
    const int restored = RestoreMatchingLocked(nullptr);
    seen_libraries_.clear();
    return restored;
}

int ElfGotPatcher::RestoreMatchingLocked(void* replacement_filter) noexcept {
    if (patched_slots_.empty()) return 0;
    const std::size_t page_size = QuerySystemPageSize();
    const std::vector<MemoryRegion> regions = ReadProcessMemoryMaps();
    int restored = 0;
    std::vector<PatchedSlot> remaining;
    remaining.reserve(patched_slots_.size());

    for (const auto& item : patched_slots_) {
        if (replacement_filter != nullptr && item.replacement != replacement_filter) {
            remaining.push_back(item);
            continue;
        }
        const auto addr = reinterpret_cast<std::uintptr_t>(item.slot);
        const MemoryRegion* region = FindMemoryRegion(regions, addr, sizeof(void*));
        if (region == nullptr || (region->prot & PROT_READ) == 0) continue;
        void* current = __atomic_load_n(item.slot, __ATOMIC_ACQUIRE);
        if (current == item.written_value && item.original_value != nullptr &&
            WriteSlotWithExactProtRestore(item.slot, item.original_value, page_size, regions)) {
            ++restored;
        }
    }

    patched_slots_ = std::move(remaining);
    return restored;
}

}  // namespace modlab::nativeio
