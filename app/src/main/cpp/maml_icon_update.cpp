// SPDX-License-Identifier: Apache-2.0
#include "maml_icon_update.h"
#include "arm64_aot_analyzer.h"
#include "launcher_glass_patch.h"
#include "lsposed_hook_backend.h"
#include <sys/mman.h>
#include <unistd.h>

extern "C" {
extern const uint8_t kh_update_proxy[], kh_update_sync[], kh_update_clock[],
    kh_update_refresh[], kh_update_end[];
}

void InstallMamlIconUpdate(const IconHighlightImage& image, MamlIconUpdate update) {
    if (!update) return;
    const auto base = uintptr_t(image.base);
    const uintptr_t calls[] = {base + update.proxyCall, base + update.clockCall};
    const uint8_t* entries[] = {kh_update_proxy, kh_update_clock};
    const uint8_t* original[] = {kh_update_sync, kh_update_refresh};
    const long page = sysconf(_SC_PAGESIZE);
    const auto offset = [](const uint8_t* label) {
        return uintptr_t(label) - uintptr_t(kh_update_proxy);
    };
    if (page <= 0 || offset(kh_update_end) > size_t(page)) return;
    auto* code = static_cast<uint8_t*>(AllocateLauncherGlassCode(calls, 2, page));
    if (!code) return;
    memcpy(code, kh_update_proxy, offset(kh_update_end));
    memcpy(code + offset(kh_update_clock), &update.timerLoad, sizeof(update.timerLoad));
    const uint32_t before[] = {update.proxyBranch, update.clockBranch};
    uint32_t after[2]{};
    for (unsigned i = 0; i < 2; ++i) {
        const size_t site = calls[i] - base;
        const size_t target = kh::arm64::DecodeBranch26(image, site);
        const auto entry = uintptr_t(code) + offset(entries[i]);
        auto* fallback = code + offset(original[i]);
        uint32_t branch;
        if (kh::arm64::ReadWord(image, site) != before[i] || !target ||
            !LauncherGlassBranch(calls[i], entry, &after[i]) ||
            !LauncherGlassBranch(uintptr_t(fallback), base + target, &branch)) {
            munmap(code, page);
            return;
        }
        after[i] |= 0x80000000u; // BL rather than B, preserving the Dart caller's PC.
        memcpy(fallback, &branch, sizeof(branch));
    }
    if (!SealLauncherGlassCode(code, page)) {
        munmap(code, page);
        return;
    }
    // Independent no-op checks; either call can retain its original behavior.
    bool linked = false;
    for (unsigned i = 0; i < 2; ++i) {
        if (PatchArm64Instruction(reinterpret_cast<void*>(calls[i]), before[i], after[i]) == kHookSuccess)
            linked = true;
    }
    if (!linked) munmap(code, page);
}
