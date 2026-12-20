// Slow path of the generated GL stubs: x16 holds the command index. Resolve it
// (this also creates the GL context on the first call), then jump to the
// real function with all argument registers untouched.
.text
.globl _wmgl_bridge_slow_path
.p2align 2
_wmgl_bridge_slow_path:
    stp x29, x30, [sp, #-16]!
    mov x29, sp
    sub sp, sp, #192
    stp x0, x1, [sp, #0]
    stp x2, x3, [sp, #16]
    stp x4, x5, [sp, #32]
    stp x6, x7, [sp, #48]
    stp q0, q1, [sp, #64]
    stp q2, q3, [sp, #96]
    stp q4, q5, [sp, #128]
    stp q6, q7, [sp, #160]
    mov x0, x16
    bl _bridge_resolve
    mov x16, x0
    ldp x0, x1, [sp, #0]
    ldp x2, x3, [sp, #16]
    ldp x4, x5, [sp, #32]
    ldp x6, x7, [sp, #48]
    ldp q0, q1, [sp, #64]
    ldp q2, q3, [sp, #96]
    ldp q4, q5, [sp, #128]
    ldp q6, q7, [sp, #160]
    add sp, sp, #192
    ldp x29, x30, [sp], #16
    br x16
