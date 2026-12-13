// SPDX-License-Identifier: Apache-2.0
#pragma once
#include "arm64_dart_entry_index.h"

struct CarouselIdleSites {
    size_t prepare = 0;
    size_t eager = 0;
    size_t visible = 0;
    size_t drag = 0;
    explicit operator bool() const { return prepare && eager && visible && drag; }
};

CarouselIdleSites ResolveCarouselIdle(const Arm64DartEntryIndex& image);
void InstallCarouselIdle(const IconHighlightImage& image, CarouselIdleSites sites);
