// SPDX-License-Identifier: Apache-2.0
#include "carousel_idle.h"
#include "arm64_aot_analyzer.h"

// Match the whole chain. A partial match cannot distinguish the front of a
// carousel from a card actually visible on the workspace.
CarouselIdleSites ResolveCarouselIdle(const Arm64DartEntryIndex& image) {
    using namespace kh::arm64;
    CarouselIdleSites sites;
    unsigned prepare = 0, eager = 0, visible = 0, drag = 0, parent = 0, context = 0;
    image.VisitCandidates(true, [&](size_t e, uint32_t first) {
        if (first != 0xa9bf79fd || ReadWord(image, e+4) != 0xaa0f03fd) return true;
        const auto w = [&](size_t i) { return ReadWord(image, e+i); };
        const auto call = [&](size_t i) { return DecodeBranch26(image, e+i); };
        // _prepareMamlWidgetInfo creates a service cell (-104) with a boxed
        // local id at 0x143, then registers it with the MAML controller.
        if (w(8) == 0xd100e1ef && w(0x10) == 0xf81f83a1 && w(0xec) == 0xf81d03a3 &&
            w(0x254) == 0xf85f83a1 && w(0x258) == 0xb840b022 && w(0x268) == 0xb840b041 &&
            w(0x270) == 0xb845b022 && w(0x29c) == 0xf85d03a2 && w(0x2c0) == 0xaa0203e1 &&
            w(0x2c4) == 0xf9432b64 && call(0x2c8) && w(0x2cc) == 0xf85d03a0) {
            const auto model = call(0xe4);
            if (model && ReadWord(image, model+0x25c) == 0xd2802871 &&
                ReadWord(image, model+0x260) == 0xb8316860 &&
                ReadWord(image, model+0x390) == 0x92800ce0 &&
                ReadWord(image, model+0x394) == 0xf8047060) {
                sites.prepare = e+0x2c0;
                ++prepare;
            }
        }
        // The host's page-settled handler chooses the current item or its
        // fallback from the same pair. Screen ids are unboxed int64 values.
        if (w(8) == 0xd100e1ef && w(0x10) == 0xb8473020 && w(0x8c) == 0xb8473022 &&
            w(0x9c) == 0xb840b043 && w(0xa8) == 0x540000a1 && w(0xac) == 0xb8407043 &&
            w(0xc0) == 0xf842f043 && w(0xc4) == 0xf81f03a3 && call(0xe8)) ++parent;
        // _buildMamlWidgetFromPrepared captures model and controller at 0x17/0x1b.
        if (w(8) == 0xd10161ef && w(0x38) == 0xf85e83a2 && w(0x3c) == 0xb8017022 &&
            w(0x60) == 0xb8417040 && w(0x68) == 0xd28022f1 && w(0x94) == 0xb801b060 &&
            w(0xb0) == 0xb8417061 && w(0xbc) == 0xb80d7080) ++context;
        if (w(8) == 0xf9400fa0 && w(12) == 0xb8417001 && w(0x14) == 0xb840f020 &&
            w(0x1c) == 0xb840f002 && w(0x24) == 0x6b16005f && w(0x28) == 0x540000a1 &&
            w(0x3c) == 0xb841b020 && w(0x44) == 0xaa0003e1 &&
            w(0x48) == 0xf9432b64 && w(0x50) == 0xaa1603e0) {
            const auto resume = call(0x4c);
            if (resume && ReadWord(image, resume+8) == 0xd100a1ef &&
                ReadWord(image, resume+12) == 0xf81f03a1 &&
                ReadWord(image, resume+0x44) == 0x9100c2c0 &&
                ReadWord(image, resume+0x48) == 0xf81f83a0) {
                sites.eager = e+0x44;
                ++eager;
            }
        }
        // Only branch from the carousel's true result into the original
        // workspace page check (including unknown-page and fold handling).
        if (w(8) == 0xd10061ef && w(12) == 0xf81f83a1 && w(16) == 0xb840b020 &&
            w(0x20) == 0xb840b002 && w(0x28) == 0xf8447043 && w(0x2c) == 0xb101a07f &&
            w(0x30) == 0x54000181 && w(0x34) == 0xb841f020 && w(0x48) == 0xb8493001 &&
            call(0x50) && w(0x54) == 0xaa1d03ef && w(0x58) == 0xa8c179fd &&
            w(0x5c) == 0xd65f03c0 && w(0xe8) == 0xf842f001 && w(0xec) == 0xf81f03a1 &&
            call(0x114) && w(0x118) == 0xb6f800a0 && w(0x12c) == 0xf85f03a1 &&
            w(0x130) == 0xeb00003f && call(0x140)) {
            sites.visible = e+0x54;
            ++visible;
        }
        // onDragStart reaches this assignment only for a dragged service card.
        if (w(8) == 0xd10021ef && w(12) == 0xaa0103e3 && call(0x18) &&
            w(0x1c) == 0x372000c0 && w(0x24) == 0xb8463001 && w(0x2c) == 0x910082c2 &&
            call(0x30) && w(0x34) == 0xaa1603e0) {
            sites.drag = e+0x2c;
            ++drag;
        }
        return true;
    });
    if (prepare != 1 || eager != 1 || visible != 1 || drag != 1 || parent != 1 || context != 1)
        return {};
    return sites;
}
