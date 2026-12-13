# SPDX-License-Identifier: Apache-2.0
"""Execute short 1029 AOT paths against synthetic Dart fields, stopping before managed calls."""
import struct

from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM
from unicorn import arm64_const as arm

STACK, THREAD, TABLE, POOL, NULL, STATE = (0x40008000, 0x41000000, 0x42000000,
                                          0x43000000, 0x44000001, 0x44001001)
END = 0x45000000


def exercise(image, report):
    def entry(name):
        [(address, _)] = image.syms[name]
        return address

    def run(start, stops, values, registers):
        cpu = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
        page = start & ~4095
        cpu.mem_map(page, 8192)
        cpu.mem_write(page, bytes(image.mapped[page:page + 8192]))
        for base, size in ((STACK-4096, 8192), (THREAD, 4096), (TABLE, 0x10000),
                           (POOL, 0x80000), (NULL-1, 0x4000), (END, 4096)):
            cpu.mem_map(base, size)
        for address, value in {THREAD+0x78: TABLE, **values}.items():
            cpu.mem_write(address, struct.pack("<Q", value))
        for i, value in {15: STACK, 22: NULL, 26: THREAD, 27: POOL, 29: STACK,
                         30: END, **registers}.items():
            cpu.reg_write(getattr(arm, f"UC_ARM64_REG_X{i}"), value)
        for _ in range(64):
            pc = cpu.reg_read(arm.UC_ARM64_REG_PC) or start
            if pc in stops:
                return pc, cpu.reg_read(arm.UC_ARM64_REG_X0)
            cpu.emu_start(pc, END, count=1)
        raise ValueError("branch did not reach a verified boundary")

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
    return cases
