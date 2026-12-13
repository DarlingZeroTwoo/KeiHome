// SPDX-License-Identifier: Apache-2.0
#include "carousel_idle.h"
#include <cassert>
#include <fstream>
#include <string>
#include <vector>

static CarouselIdleSites resolve(const std::vector<uint8_t>& bytes, bool indexed = true) {
    IconHighlightRange range{0, bytes.size(), true};
    IconHighlightImage image{bytes.data(), bytes.size(), &range, 1};
    return ResolveCarouselIdle(Arm64DartEntryIndex(image, indexed ? Arm64DartEntryIndex::kMaxEntries : 0));
}

int main(int argc, char** argv) {
    assert(argc > 1);
    bool tested = false;
    for (int i = 1; i < argc; ++i) {
        std::ifstream f(argv[i], std::ios::binary | std::ios::ate);
        assert(f && f.tellg() > 0);
        std::vector<uint8_t> bytes(f.tellg());
        f.seekg(0);
        assert(f.read(reinterpret_cast<char*>(bytes.data()), bytes.size()));
        const auto s = resolve(bytes);
        if (std::string(argv[i]).find("/1029/") == std::string::npos) {
            assert(!s);
            continue;
        }
        tested = true;
        for (const auto& a : {s, resolve(bytes, false)}) {
            assert(a.prepare == 0x16147e8 && a.eager == 0x161a41c);
            assert(a.visible == 0x1a09444 && a.drag == 0xc78fe8);
        }
        for (size_t site : {s.prepare, s.eager, s.visible, s.drag, size_t(0x1614a64),
                            size_t(0x1619a5c), size_t(0x10d6d4c), size_t(0x1a094d8)}) {
            bytes[site] ^= 1;
            assert(!resolve(bytes));
            bytes[site] ^= 1;
        }
        const auto copy = bytes;
        bytes.insert(bytes.end(), copy.begin(), copy.end());
        assert(!resolve(bytes));
    }
    assert(tested);
}
