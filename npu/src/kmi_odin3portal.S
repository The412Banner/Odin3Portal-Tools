/* SPDX-License-Identifier: GPL-2.0 */
/*
 * Kernel ABI glue for 6.6.87-android15-8-maybe-dirty-4k (AYN Odin 3 Portal,
 * firmware Odin3Portal_V1.0.0.259_20261202). Every number here was read from the
 * device's own vendor_dlkm/system_dlkm modules with tools/extract_kmi.py:
 * symbol CRCs (__versions), struct module size 0x600 with init at 0x188,
 * and the kCFI type hash of int (*)(void).
 */
	.section .init.text, "ax", @progbits
	.align 2
	.word 0x36b1c5a6		/* kCFI hash: int (*)(void) */
	.global init_module
	.type init_module, %function
init_module:
	b	odin_npu_init

	.section .modinfo, "a", @progbits
	.asciz "license=GPL"
	.asciz "author=The412Banner"
	.asciz "description=Turn on the Hexagon NPU (CDSP) of the AYN Odin 3 Portal"
	.asciz "name=odin_npu"
	.asciz "vermagic=6.6.87-android15-8-maybe-dirty-4k SMP preempt mod_unload modversions aarch64"

	.section __versions, "a", @progbits
	.align 3
	.quad 0x4e276f37
	.asciz "module_layout"
	.balign 64, 0
	.quad 0x92997ed8
	.asciz "_printk"
	.balign 64, 0
	.quad 0x7c497915
	.asciz "of_find_node_opts_by_path"
	.balign 64, 0
	.quad 0x8a964733
	.asciz "of_find_property"
	.balign 64, 0
	.quad 0x1cbd13c2
	.asciz "of_platform_device_create"
	.balign 64, 0

	.section .gnu.linkonce.this_module, "aw", @progbits
	.align 6
	.global __this_module
	.type __this_module, %object
__this_module:
	.space 0x18
	.asciz "odin_npu"
	.org __this_module + 0x188
	.quad init_module
	.org __this_module + 0x600
	.size __this_module, 0x600

	/* the arm64 module loader expects these sections to exist */
	.section .plt, "ax", @progbits
	.space 1024
	.section .init.plt, "ax", @progbits
	.space 1024
	.section .text.ftrace_trampoline, "ax", @progbits
	.space 1024
