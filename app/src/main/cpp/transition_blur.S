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
// Folder only. X0 is the animation context, X1 the controller, X2 the
// style selector. Saved compressed identities are never dereferenced. Bound
// reuse from the last actual call, even if progress stalls indefinitely.
.global kh_folder_start, kh_folder_back, kh_folder_skip, kh_folder_flag, kh_folder_state
kh_folder_start:
    nop
    stp x16, x17, [x15, #-48]!
    stp x13, x14, [x15, #16]
    mrs x17, nzcv
    str x17, [x15, #32]
    ldr x17, .Lstate
    ldr x16, .Lflag
    ldar w16, [x16]
    cbz w16, .Lreset
    fcvtzs x16, d0, #3
    scvtf d0, x16, #3
    sub x13, x16, #1
    cmp x13, #6
    b.hi .Lreset
    // Same compressed parameter read as _setFolderClingBlur. Do not
    // suppress the launcher's missing-parameter check.
    ldur w13, [x1, #0x23]
    cmp w13, w22
    b.eq .Lreset
    // Keep all four 32-bit identities separate. X26 identifies the isolate.
    bfi x13, x16, #32, #3
    ldr x14, [x17]
    cmp x14, x13
    b.ne .Lpublish
    ldr x14, [x17, #8]
    cmp x14, x26
    b.ne .Lpublish
    mov w16, w0
    bfi x16, x1, #32, #32
    ldr x14, [x17, #16]
    cmp x14, x16
    b.ne .Lpublish
    ldr w14, [x17, #24]
    cmp w14, w2
    b.ne .Lpublish
    ldr x16, [x17, #32]
    mrs x14, cntvct_el0
    sub x16, x14, x16
    mrs x14, cntfrq_el0
    cmp x16, x14, lsr #5
    b.hs .Lpublish
    ldr x17, [x15, #32]
    msr nzcv, x17
    ldp x13, x14, [x15, #16]
    ldp x16, x17, [x15], #48
kh_folder_skip:
    nop
.Lpublish:
    mrs x14, cntvct_el0
    mov w16, w0
    bfi x16, x1, #32, #32
    stp x13, x26, [x17]
    str x16, [x17, #16]
    str w2, [x17, #24]
    str x14, [x17, #32]
    b .Lcall
.Lreset:
    str xzr, [x17]
.Lcall:
    ldr x17, [x15, #32]
    msr nzcv, x17
    ldp x13, x14, [x15, #16]
    ldp x16, x17, [x15], #48
kh_folder_back:
    nop
.balign 8
kh_folder_flag:
.Lflag: .quad 0
kh_folder_state:
.Lstate: .quad 0
kh_blur_end:
.section .note.GNU-stack,"",%progbits
