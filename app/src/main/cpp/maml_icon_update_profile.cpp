// SPDX-License-Identifier: Apache-2.0
#include "maml_icon_update.h"
#include "arm64_aot_analyzer.h"

namespace {
using namespace kh::arm64;

// Verify the entire body of the two paths we can omit. In particular, Pad
// also writes a tag into the proxy, so a match of the weak target alone is
// insufficient there.
bool sameProxy(const IconHighlightImage& im, size_t p) {
    const auto w = [&](size_t at) { return ReadWord(im, p + at); };
    if (!p || !Contains(im, p, 0x80)) return false;
    const size_t weak = DecodeBranch26(im, p+0x28);
    return weak && ReadWord(im, weak) == 0xd2824382 && ReadWord(im, weak+4) == 0xf2a000a2 &&
           DecodeBranch26(im, weak+8, false) &&
           w(0) == 0xa9bf79fd && w(4) == 0xaa0f03fd && w(8) == 0xd10041ef &&
           w(12) == 0xaa0103e0 && w(0x10) == 0xf81f03a1 && w(0x14) == 0xb841f002 &&
           w(0x18) == 0x8b1c8042 && w(0x1c) == 0xf81f83a2 && DecodePoolPair(im, p+0x20) &&
           w(0x2c) == 0xf85f03a1 && w(0x30) == 0xb8007001 && w(0x34) == 0xf85f83a2 &&
           w(0x38) == 0xb8013040 && w(0x3c) == 0x385ff050 && w(0x40) == 0x385ff011 &&
           w(0x44) == 0x8a500a30 && w(0x48) == 0xea5c821f && w(0x4c) == 0x54000040 &&
           DecodeBranch26(im, p+0x50) && w(0x54) == 0xb840b023 && w(0x58) == 0x8b1c8063 &&
           w(0x5c) == 0x6b16007f && w(0x60) == 0x540000e0 && w(0x64) == 0x9100c2c1 &&
           w(0x68) == 0xb800f041 && w(0x6c) == 0xaa1603e0 && w(0x70) == 0xaa1d03ef &&
           w(0x74) == 0xa8c179fd && w(0x78) == 0xd65f03c0 && DecodeBranch26(im, p+0x7c);
}

// Copy only the proven timer displacement. Some earlier builds have one
// fewer compressed field. A non-null timer always needs the stock cancel.
uint32_t clockTimerLoad(const IconHighlightImage& im, size_t p) {
    if (!p || !Contains(im, p, 0x78)) return 0;
    const auto w = [&](size_t at) { return ReadWord(im, p + at); };
    const uint32_t timer = w(0x28);
    if (!((timer == 0xb843b001 && w(0x48) == 0xb803b076) ||
          (timer == 0xb843f001 && w(0x48) == 0xb803f076))) return 0;
    if (w(0) != 0xa9bf79fd || w(4) != 0xaa0f03fd || w(8) != 0xd10081ef ||
        w(12) != 0xf81f83a1 || w(0x10) != 0xd2800061 || !DecodeBranch26(im, p+0x14) ||
        w(0x18) != 0xaa0003e2 || w(0x1c) != 0xf85f83a0 || w(0x20) != 0xf81f03a2 ||
        w(0x24) != 0xb800f040 || w(0x2c) != 0x8b1c8021 || w(0x30) != 0x6b16003f ||
        w(0x34) != 0x54000061 || w(0x38) != 0xaa0003e3 || w(0x3c) != 0x14000003 ||
        !DecodeBranch26(im, p+0x40) || w(0x44) != 0xf85f83a3 || w(0x4c) != 0xb840b060 ||
        w(0x50) != 0x8b1c8000 || w(0x54) != 0x6b16001f || w(0x58) != 0x54000c40 ||
        w(0x5c) != 0xb8433001 || w(0x60) != 0x8b1c8021 || w(0x64) != 0x362000a1 ||
        w(0x68) != 0xaa1603e0 || w(0x6c) != 0xaa1d03ef || w(0x70) != 0xa8c179fd ||
        w(0x74) != 0xd65f03c0) return 0;
    // ldur w1, [x0, #timer] -> ldur w16, [x1, #timer].
    return (timer & ~0x3ffu) | 0x30u;
}
} // namespace

MamlIconUpdate ResolveMamlIconUpdate(const Arm64DartEntryIndex& image) {
    MamlIconUpdate result;
    image.VisitCandidates(true, [&](size_t e, uint32_t first) {
        if (first != 0xa9bf79fd || ReadWord(image, e+4) != 0xaa0f03fd) return true;
        const auto w = [&](size_t at) { return ReadWord(image, e + at); };
        if (w(8) != 0xd10041ef || w(0x14) != 0xaa0203e3 || w(0x58) != 0xf85f83a3 ||
            w(0x70) != 0x54000120 || w(0x90) != 0xd63f0120 ||
            w(0x94) != 0xf85f83a1 || w(0x9c) != 0xf85f83a1 ||
            w(0xa4) != 0xaa1603e0 || w(0xb0) != 0xd65f03c0) return true;
        const size_t proxy = DecodeBranch26(image, e+0x98);
        if (proxy != e + 0xb4 || !sameProxy(image, proxy)) return true;
        const uint32_t timer = clockTimerLoad(image, DecodeBranch26(image, e+0xa0));
        if (!timer) return true;
        if (result) {
            result = {};
            return false;
        }
        result = {e+0x98, e+0xa0, w(0x98), w(0xa0), timer};
        return true;
    });
    return result;
}
