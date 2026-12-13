// SPDX-License-Identifier: Apache-2.0
// Replay the original unboxed progress load. Only D0 is dead at either site.
// Quantize to eighths without branches on FP flags or changing integer NZCV.
.section .rodata.transition_blur,"a",%progbits
.balign 8
.global kh_blur_start, kh_blur_back, kh_blur_flag, kh_blur_end
kh_blur_start:
    nop
    str x16, [x15, #-16]!
    ldr x16, 1f
    ldar w16, [x16]
    cbz w16, 2f
    fcvtzs x16, d0, #3
    scvtf d0, x16, #3
2:  ldr x16, [x15], #16
kh_blur_back:
    nop
.balign 8
kh_blur_flag:
1:  .quad 0
kh_blur_end:
.section .note.GNU-stack,"",%progbits
