# SPDX-License-Identifier: Apache-2.0
"""Execute short 1029 AOT paths against synthetic Dart fields, stopping before managed calls."""
import struct


STACK, THREAD, TABLE, POOL, NULL, STATE = (0x40008000, 0x41000000, 0x42000000,
                                          0x43000000, 0x44000001, 0x44001001)
END = 0x45000000


def exercise(image, report, dock_patches=(), remote_samples=None):
    from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM
    from unicorn import arm64_const as arm
    from launcher_remote_fixture import check_remote

    def entry(name):
        [(address, _)] = image.syms[name]
        return address

    def run(start, stops, values, registers, expected_words=None, *, fp=None, expected_fp=None, expected_x=None):
        cpu = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
        page = start & ~4095
        cpu.mem_map(page, 8192)
        cpu.mem_write(page, bytes(image.mapped[page:page + 8192]))
        for base, size in ((STACK-4096, 8192), (THREAD, 4096), (TABLE, 0x10000),
                           (POOL, 0x80000), (NULL-1, 0x4000), (END, 4096)):
            cpu.mem_map(base, size)
        for address, value in {THREAD+0x78: TABLE, **values}.items():
            cpu.mem_write(address, value if isinstance(value, bytes) else struct.pack("<Q", value))
        for i, value in {15: STACK, 22: NULL, 26: THREAD, 27: POOL, 29: STACK,
                         30: END, **registers}.items():
            cpu.reg_write(getattr(arm, f"UC_ARM64_REG_X{i}"), value)
        for i, value in (fp or {}).items():
            cpu.reg_write(getattr(arm, f"UC_ARM64_REG_D{i}"), double_bits(value))
        for _ in range(160):
            pc = cpu.reg_read(arm.UC_ARM64_REG_PC) or start
            if pc in stops:
                for addr, value in (expected_words or {}).items():
                    assert struct.unpack("<I", cpu.mem_read(addr, 4))[0] == value, hex(addr)
                for i, value in (expected_fp or {}).items():
                    assert cpu.reg_read(getattr(arm, f"UC_ARM64_REG_D{i}")) == double_bits(value), (hex(pc), i, value)
                for i, value in (expected_x or {}).items():
                    assert cpu.reg_read(getattr(arm, f"UC_ARM64_REG_X{i}")) == value, (hex(pc), i, value)
                return pc, cpu.reg_read(arm.UC_ARM64_REG_X0)
            cpu.emu_start(pc, END, count=1)
        raise ValueError("branch did not reach a verified boundary")

    def double_bits(value):
        return struct.unpack("<Q", struct.pack("<d", value))[0]

    cases = []
    folder = report["roles"]["FolderHelper._applyDefaultFolderTitle"][1]
    check, = folder["FolderInfoModel.isTitleEditedByUser"]
    write = min(folder["FolderInfoModel.setTitle"])
    for edited in (False, True):
        pc, _ = run(check+4, {END, write}, {STACK-8: STATE, STACK+8: END},
                    {0: NULL + (32 if edited else 48)})
        assert pc == (END if edited else write)
        cases.append(f"late suggestion, edited={edited}")

    # Different generation, same generation but released, and still owned.
    for current in (6, 7):
        for held in (STATE, STATE+32):
            for boxed in (False, True):
                token = STATE+128
                env = {TABLE+0x45f0: token if boxed else current*2, token+7: current,
                       TABLE+0x45e8: held, POOL+0x61300: STATE}
                _, result = run(entry("RecentsStatusBarController._owns"), {END}, env, {1: 7, 2: STATE})
                accepted = current == 7 and held == STATE
                assert result == NULL + (32 if accepted else 48)
                cancel, edges = report["roles"]["RecentsStatusBarController.cancelTentative"]
                release, = edges["RecentsStatusBarController._cancelReleaseFallback"]
                pc, _ = run(cancel+0x68, {END, release}, {**env, STACK+8: END}, {0: 14})
                assert pc == (release if accepted else END)
                cases.append(f"owns/cancel generation={current}, tentative={held == STATE}, boxed={boxed}")

    # Do not call Flutter. Distinguish allocation, restart, active reuse and timer cancellation.
    tick, edges = report["roles"]["_RemoteComposeViewState._ensureTicking"]
    starts = edges["Ticker.start"]
    create, = edges["TickerProviderStateMixin.createTicker"]
    allocation = tick + 0x54
    assert create == allocation + 12 and struct.unpack_from("<I", image.mapped, allocation)[0] >> 26 == 37
    cancel, = edges["_Timer.cancel"]
    assert len(starts) == 2
    for timer in (NULL, STATE+192):
        for ticker, active, expected in ((NULL, NULL, allocation), (STATE+256, NULL, starts[1]),
                                          (STATE+256, STATE+128, END)):
            pc, _ = run(tick, {cancel, allocation, END, *starts},
                        {STATE+0x27: timer, STATE+0x1f: ticker, ticker+7: active}, {1: STATE})
            assert pc == (cancel if timer != NULL else expected)
            cases.append(f"timer={timer != NULL}, ticker={ticker != NULL}, active={active != NULL}")
    # Enter just after each managed predicate. The 1029 decision must retain
    # listener-driven clocks, marquee and particles even without document animation.
    _, edges = report["roles"]["_RemoteComposeViewState._maybeStartTicker"]
    animates, = edges["RemoteComposeDocument.animates"]
    marquee, = edges["_RemoteComposeViewState._hasMarquee"]
    particles, = edges["RemoteComposeDocument.hasParticleSystem"]
    dispose, = edges["_WidgetTicker.dispose"]
    cancel = min(edges["_Timer.cancel"])
    env = {STACK-16: STATE, STATE+0x1b: STATE+512, STATE+0x1f: STATE+256,
           STATE+0x27: STATE+192, STACK+8: END}
    for origin, fallback in ((animates, marquee), (marquee, particles)):
        for enabled in (True, False):
            pc, _ = run(origin+4, {fallback, cancel, dispose, END}, env,
                        {0: NULL + (32 if enabled else 48)})
            assert pc == (cancel if enabled else fallback)
            cases.append(f"predicate={origin:#x}, enabled={enabled}")
    for particle in (False, True):
        for listener in (False, True):
            pc, _ = run(particles+4, {cancel, dispose, END},
                        {**env, STACK-8: NULL + (32 if listener else 48)},
                        {0: NULL + (32 if particle else 48)})
            assert pc == (cancel if particle or listener else dispose)
            cases.append(f"particle={particle}, listener={listener}")
    # Respect the sentinel and requested delay even when there is a frame-rate limit.
    clamp, edges = report["roles"]["RemoteComposeFrameDriver.clampNextFrame"]
    fps, = edges["RemoteComposeFrameDriver._defaultFps"]
    unsigned = (1 << 64) - 1
    pc, result = run(clamp, {END, fps}, {}, {2: unsigned})
    assert pc == END and result == unsigned
    cases.append("frame sentinel stays -1")
    for interval in (0, 1, 8, 900):
        pc, result = run(clamp, {END, fps}, {}, {2: interval})
        assert pc == fps and result == max(1, interval)
        cases.append(f"frame request={interval}")
    # Resume after the VM rounding helper, with a simulated minimum delay.
    for requested in (1, 16, 17, 1000):
        pc, result = run(clamp + 0xc4, {END}, {STACK+8: END}, {1: 17, 19: requested})
        assert pc == END and result == max(17, requested)
        cases.append(f"frame floor=17 request={requested}")
    check_remote(run, entry, report, cases, remote_samples)
    # The player has its own post-frame queue, separate from the document ticker.
    player, _ = report["roles"]["_RemoteComposePlayerViewState._scheduleNextFrame"]
    for pending in (False, True):
        pc, _ = run(player + 0x24, {player + 0x48, END},
                    {STATE + 0x1f: NULL + (32 if pending else 48), STACK + 8: END}, {0: STATE})
        assert pc == (END if pending else player + 0x48)
        cases.append(f"player frame coalescing pending={pending}")

    # A removed player can clear its own slot and/or its own state updater.
    # Neither slot may invalidate a newer attachment. Test the actual stores.
    removed = entry("ViewWidgetConverter._onRemoteComposePlayerRemoved")
    player, replacement = STATE + 0x200, STATE + 0x400
    for owner in (player, replacement):
        for updater in (NULL, player + 32, replacement + 32):
            installed = player + 32
            run(removed, {END}, {STATE + 0x17b: owner, STATE + 0x17f: installed, player + 0xf: updater},
                {1: STATE, 2: player},
                {STATE + 0x17b: NULL if owner == player else owner,
                 STATE + 0x17f: NULL if updater == installed else installed})
            cases.append(f"player detached current={owner == player} updater={updater == installed} empty={updater == NULL}")

    changed, edges = report["roles"]["_RemoteComposeViewState.didUpdateWidget"]
    apply, = edges["RemoteComposeDocument.applyUpdate"]
    for displayable in (False, True):
        for previous_partial in (False, True):
            pc, _ = run(changed + 0x250, {apply, changed + 0x344},
                        {STACK - 8: STATE, STATE + 0x1b: player, player + 0xaf: NULL + (32 if previous_partial else 48)},
                        {0: NULL + (32 if displayable else 48)})
            assert pc == (apply if displayable and not previous_partial else changed + 0x344)
            cases.append(f"document update displayable={displayable} priorFlag={previous_partial}")
    release, = edges["RemoteComposeState.disposePersistentOffscreen"]
    for shared in (False, True):
        pc, _ = run(changed + 0x360, {release, changed + 0x380},
                    {player + 0x27: STATE, replacement + 0x27: STATE if shared else STATE + 32},
                    {1: player, 2: replacement})
        assert pc == (changed + 0x380 if shared else release)
        cases.append(f"document state shared={shared}")

    # Stale decodes dispose their own image. They must not replace the current
    # value or schedule disposal of an image already in use by a newer request.
    update, edges = report["roles"]["HotseatThemeBackground.update"]
    dispose, = edges["Image.dispose"]
    publish, = edges["RxObjectMixin.value="]
    defer, = edges["HotseatThemeBackground._disposeAfterFrame"]
    assert publish + 8 == defer
    for generation in (6, 7):
        pc, _ = run(update + 0x158, {update + 0x16c, update + 0x1d4},
                    {STACK - 0x70: STATE, STACK - 0x80: generation, STATE + 0xb: 7}, {})
        assert pc == update + (0x1d4 if generation == 7 else 0x16c)
        cases.append(f"dock decode current={generation == 7}")
    for has_image in (False, True):
        value = STATE + 256 if has_image else NULL
        pc, _ = run(update + 0x1ac, {dispose, update + 0x1cc},
                    {STACK - 0x78: STATE, STATE + 0x17: value}, {})
        assert pc == (dispose if has_image else update + 0x1cc)
        cases.append(f"superseded dock image disposable={has_image}")
        for old in (NULL, STATE + 512):
            pc, _ = run(update + 0x22c, {publish, update + 0x24c},
                        {STACK - 0x78: STATE, STATE + 0x17: value}, {0: old})
            assert pc == (publish if has_image or old != NULL else update + 0x24c)
            cases.append(f"dock replace old={old != NULL} new={has_image}")
    after, edges = report["roles"]["HotseatThemeBackground._disposeAfterFrame"]
    end_frame, = edges["SchedulerBinding.endOfFrame"]
    for previous in (NULL, STATE):
        pc, _ = run(after + 0x28, {END, end_frame}, {STACK + 8: END, TABLE + 0x11d0: STATE},
                    {0: previous})
        assert pc == (END if previous == NULL else end_frame)
        cases.append(f"defer previous dock image={previous != NULL}")

    loader, edges = report["roles"]["_loadBytes"]
    lookup, = edges["ThemeResourcesSystem.getResBitmap"]
    assert lookup == loader + 0x164
    for value, length in ((NULL, 0), (STATE, 0), (STATE, 171)):
        pc, _ = run(lookup + 16, {loader + 0x184, loader + 0x188}, {STATE + 0x13: length * 2}, {0: value})
        assert pc == loader + (0x184 if length else 0x188)
        cases.append(f"dock bitmap present={value != NULL} bytes={length}")
    parse, edges = report["roles"]["HotseatThemeBackgroundData.parse"]
    chunk, = edges["decodeNinePatchChunk"]
    slice_image, = edges["HotseatThemeBackgroundData._sliceFromChunk"]
    for data in (NULL, STATE):
        pc, _ = run(chunk + 4, {slice_image, parse + 0x98}, {STACK - 0xa8: STATE}, {0: data})
        assert pc == (parse + 0x98 if data == NULL else slice_image)
        cases.append(f"dock nine-patch present={data != NULL}")
    for width, height in ((1, 8), (8, 1), (2, 2), (200, 48)):
        pc, _ = run(parse + 0xa0, {parse + 0xb8, parse + 0x148},
                    {STATE + 0xf: width, STATE + 0x17: height}, {1: STATE})
        assert pc == parse + (0x148 if min(width, height) > 1 else 0xb8)
        cases.append(f"dock source dimensions={width}x{height}")
    # Real 1029 treats a chunk as degenerate only when both split lists and all
    # four padding fields are empty. Padding alone does not supply stretch marks.
    degenerate = entry("NinePatchChunk.isDegenerate")
    x_list, y_list = STATE + 256, STATE + 512
    splits = {STATE + 7: x_list, STATE + 11: y_list}
    for nonzero in (None, x_list + 11, y_list + 11, *(STATE + d for d in (15, 23, 31, 39))):
        fields = dict(splits)
        if nonzero is not None:
            fields[nonzero] = 4
        _, flag = run(degenerate, {END}, fields, {1: STATE})
        assert flag == NULL + (32 if nonzero is None else 48)
        cases.append(f"dock degenerate chunk nonzero={nonzero}")
    slicing, edges = report["roles"]["HotseatThemeBackgroundData._sliceFromChunk"]
    pred, = edges["NinePatchChunk.isDegenerate"]
    assert pred == slicing + 0x2c and len(edges["List.last"]) == 2
    for x, y in ((0, 0), (0, 2), (2, 0), (2, 2)):
        fields = {**splits, x_list + 11: x * 2, y_list + 11: y * 2,
                  STACK - 32: STATE + 768, STATE + 768 + 15: STATE}
        pc, _ = run(pred + 4, {slicing + 0x6c, slicing + 0xc0, slicing + 0xc8}, fields, {0: NULL + 48})
        assert pc == slicing + (0xc8 if x else 0xc0 if y else 0x6c)
        cases.append(f"dock stretch marks x={x} y={y}")
    # Resume at the Rect allocation return. Equal or reversed edges yield no centerSlice.
    for left, top, right, bottom in ((7, 9, 160, 36), (0, 0, 200, 48), (5, 2, 5, 29),
                                    (3, 3, 27, 3), (20, 8, 5, 11), (5, 5, 10, 0)):
        fields = {STACK + 8: END, STACK - 40: double_bits(left), STACK - 48: double_bits(right),
                  STACK - 56: double_bits(top), STACK - 64: double_bits(bottom)}
        _, rect = run(slicing + 0x230, {END}, fields, {0: STATE})
        assert rect == (STATE if left < right and top < bottom else NULL)
        cases.append(f"dock centerSlice edges={left},{top},{right},{bottom}")
    aligned, edges = report["roles"]["HotseatThemeBackgroundWidget._buildAligned"]
    finite, = edges["OffsetBase.isFinite"]
    direct, small, adjusted = edges["HotseatThemeBackgroundWidget._buildImage"]
    allocate_size = aligned + 0xa8
    assert finite == aligned + 0x28 and adjusted == aligned + 0xf4
    for valid, width, height, expected in ((False, 128, 60, direct), (True, 0, 65, direct),
                                           (True, 32, 0, direct), (True, 120, 1, small),
                                           (True, 120, 65, allocate_size)):
        fields = {STACK - 16: STATE, STATE + 7: double_bits(width), STATE + 15: double_bits(height)}
        pc, _ = run(finite + 4, {direct, small, allocate_size}, fields, {0: NULL + (32 if valid else 48)},
                    expected_fp={2: height - 1} if expected == allocate_size else None)
        assert pc == expected
        cases.append(f"dock alignment finite={valid} size={width}x{height}")
    # _buildImage clamps its scale so each non-stretch margin plus a single
    # stretch pixel fits. Exercise horizontal and vertical constraints separately.
    build, edges = report["roles"]["HotseatThemeBackgroundWidget._buildImage"]
    density_call, = edges["DeviceConfig.systemDensity"]
    assert density_call == build + 0x13c

    def verify_scale(dims, rect, density, width, height):
        source = STATE + 256
        fields = {STACK - 8: STATE if rect else NULL, STACK - 16: source,
                  STACK - 40: double_bits(1), STACK - 48: double_bits(height), STACK - 56: double_bits(width),
                  source + 15: dims[0], source + 23: dims[1]}
        scale = 3 / density if density > 0 else 1
        if rect:
            fields.update({STATE + 7 + 8 * i: double_bits(edge) for i, edge in enumerate(rect)})
            scale = max(scale, (dims[0] - (rect[2] - rect[0]) + 1) / width,
                        (dims[1] - (rect[3] - rect[1]) + 1) / height)
        run(density_call + 4, {build + 0x1e0}, fields, {}, fp={0: density}, expected_fp={0: scale})
        cases.append(f"dock {dims} density={density} target={width}x{height} slice={rect} scale={scale}")
        return scale

    for density, width, height, slice_present in ((3, 400, 100, True), (4, 400, 100, True),
                                                  (3, 30, 100, True), (3, 400, 8, True),
                                                  (0, 400, 100, True), (4, 30, 8, False)):
        verify_scale((200, 48), (7, 9, 160, 36) if slice_present else None, density, width, height)

    decoder = entry("decodeNinePatchChunk")
    for raw, metadata in dock_patches:
        dimensions, padding, xs, ys = (metadata[key] for key in ("size", "padding", "x", "y"))
        # Enter after Dart supplies its ByteData view. Stop before the
        # growable-list allocations, then execute each actual split read.
        view, backing, data = STATE + 256, STATE + 512, STATE + 768
        memory = {view + 0x13: len(raw) * 2, view + 0x17: backing, view + 0x1b: 0,
                  backing + 7: data, data: raw}
        fields = {STACK - 0xa8: len(xs), STACK - 0xa0: len(ys)}
        fields.update({STACK - offset: val & 0xffffffff
                       for offset, val in zip((0x98, 0x90, 0x80, 0x78), padding)})
        run(decoder + 0x438, {decoder + 0x624}, memory, {0: view}, fields)
        pos = 32
        for start, end, axis in ((0x66c, 0x6d8, xs), (0x7e4, 0x850, ys)):
            for expected in axis:
                _, coord = run(decoder + start, {decoder + end}, {**memory, STACK - 0xb8: len(raw)},
                               {4: backing, 5: 0, 10: pos})
                assert coord == expected
                pos += 4
        width, height = dimensions
        rect = [xs[0] if xs else 0, ys[0] if ys else 0, xs[-1] if xs else width, ys[-1] if ys else height]
        fields = {STACK + 8: END}
        fields.update({STACK - off: double_bits(v) for off, v in zip((40, 56, 48, 64), rect)})
        _, result = run(slicing + 0x230, {END}, fields, {0: STATE})
        assert result == STATE
        scales = [dict(target=[w, h], density=d, scale=verify_scale(dimensions, rect, d, w, h))
                  for w, h, d in ((360, 96, 3), (320, 128, 3), (720, 76, 2))]
        report.setdefault("dock_fixtures", []).append(dict(metadata, center_slice=rect, scales=scales))
        cases.append(f"dock npTc {metadata['name']} centerSlice={rect}")
    return cases
