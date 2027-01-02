// Tiny original bare-metal ARM64 UART check. No OS, files, network or vendor code.
.section .text
.global _start
_start:
    ldr x0, =0x09000000
    adr x1, marker
1:  ldrb w2, [x1], #1
    cbz w2, 2f
    str w2, [x0]
    b 1b
2:  wfi
    b 2b
marker:
    .asciz "LAB_ARM64_CPU_READY\n"
