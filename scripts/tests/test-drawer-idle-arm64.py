# SPDX-License-Identifier: Apache-2.0
"""Run from the repository root with Unicorn and Android NDK LLVM tools on PATH."""

from pathlib import Path
import struct, subprocess, tempfile
import unicorn as uc
from unicorn import arm64_const as arm

obj = max(
    Path("app/.cxx").rglob("transition_blur.S.o"), key=lambda p: p.stat().st_mtime
)
symbols = {
    s.split()[2]: int(s.split()[0], 16)
    for s in subprocess.check_output(["llvm-nm", str(obj)], text=True).splitlines()
    if " kh_idle_" in s
}
with tempfile.TemporaryDirectory() as tmp:
    raw = Path(tmp) / "stub"
    subprocess.run(
        [
            "llvm-objcopy",
            "--dump-section",
            f".rodata.drawer_idle={raw}",
            str(obj),
            str(Path(tmp) / "copy"),
        ],
        check=True,
    )
    code = bytearray(raw.read_bytes())
vm = uc.Uc(uc.UC_ARCH_ARM64, uc.UC_MODE_ARM)
vm.mem_map(0x10000, 0x10000)
struct.pack_into("<Q", code, symbols["kh_idle_flag"], 0x12000)
struct.pack_into("<I", code, 0, 0x910082C2)
vm.mem_write(0x10000, bytes(code))
for tag, enabled, cid, expected in [
    (b"drawer_0_maml", 1, 94, 48),
    (b"drawer_0_maml", 0, 94, 32),
    (b"drawer_0_maml", 1, 95, 32),
    (b"mamlIcon", 1, 94, 32),
    (b"folder_icon", 1, 94, 32),
    (b"drawer", 1, 94, 32),
]:
    vm.mem_write(0x12000, struct.pack("<I", enabled))
    vm.mem_write(0x1400C, struct.pack("<I", 0x15001))
    vm.mem_write(0x15064, struct.pack("<I", 0x16001))
    vm.mem_write(0x16000, struct.pack("<QQ", cid << 12, len(tag) * 2) + tag)
    vm.reg_write(arm.UC_ARM64_REG_X1, 0x14001)
    vm.reg_write(arm.UC_ARM64_REG_X15, 0x17000)
    vm.reg_write(arm.UC_ARM64_REG_NZCV, 0xB0000000)
    vm.emu_start(0x10000, 0x10000 + symbols["kh_idle_back"], count=50)
    assert vm.reg_read(arm.UC_ARM64_REG_X2) == expected
    assert vm.reg_read(arm.UC_ARM64_REG_X15) == 0x17000
    assert vm.reg_read(arm.UC_ARM64_REG_NZCV) == 0xB0000000
print("Drawer stub passed")
