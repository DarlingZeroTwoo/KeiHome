// SPDX-License-Identifier: Apache-2.0
#include "transition_blur.h"
#include "arm64_aot_analyzer.h"
#include "launcher_glass_patch.h"
#include "monet_policy_server.h"
#include "lsposed_hook_backend.h"
#include <unistd.h>
#include <sys/mman.h>

extern "C" {
extern const uint8_t kh_blur_start[], kh_blur_back[], kh_blur_flag[], kh_blur_end[];
}

namespace {
size_t offset(const uint8_t* p) {
    return reinterpret_cast<uintptr_t>(p) - reinterpret_cast<uintptr_t>(kh_blur_start);
}
void install(const IconHighlightImage& image, size_t at, uint32_t load,
             uint32_t* enabled, uint32_t* installed) {
    const long page = sysconf(_SC_PAGESIZE);
    if (!at || page <= 0 || offset(kh_blur_end) > size_t(page) ||
        kh::arm64::ReadWord(image, at) != load) return;
    const uintptr_t site = reinterpret_cast<uintptr_t>(image.base) + at;
    auto* code = static_cast<uint8_t*>(AllocateLauncherGlassCode(&site, 1, size_t(page)));
    if (!code) return;
    const auto pc = reinterpret_cast<uintptr_t>(code);
    uint32_t branch = 0, back = 0;
    if (!LauncherGlassBranch(site, pc, &branch) ||
        !LauncherGlassBranch(pc + offset(kh_blur_back), site + 4, &back)) {
        munmap(code, size_t(page));
        return;
    }
    memcpy(code, kh_blur_start, offset(kh_blur_end));
    memcpy(code, &load, 4);
    memcpy(code + offset(kh_blur_back), &back, 4);
    memcpy(code + offset(kh_blur_flag), &enabled, sizeof(enabled));
    if (!SealLauncherGlassCode(code, size_t(page))) {
        munmap(code, size_t(page));
        return;
    }
    if (PatchArm64Instruction(reinterpret_cast<void*>(site), load, branch) == kHookSuccess)
        __atomic_store_n(installed, 1u, __ATOMIC_RELEASE);
}
}
void InstallTransitionBlur(const IconHighlightImage& image, TransitionBlurSites sites) {
    install(image, sites.folder, 0xfc5e83a0, &kh_folder_blur_enabled, &kh_folder_blur_installed);
    install(image, sites.drawer, 0xfc5f03a0, &kh_drawer_blur_enabled, &kh_drawer_blur_installed);
}
