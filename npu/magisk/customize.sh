# Install-time check: only for the AYN Odin 3 Portal chip (CQ8725S) on its tested kernel.
[ "$(getprop ro.soc.model)" = "CQ8725S" ] || abort "! Not an AYN Odin 3 (CQ8725S) - not installed"
[ "$(uname -r)" = "6.6.87-android15-8-maybe-dirty-4k" ] || ui_print "! Kernel $(uname -r) is not the tested one: the module will skip itself"
ui_print "- Odin NPU: the NPU turns on about 10 s after each boot"
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/npu-on.sh" 0 0 0755
set_perm "$MODPATH/odin_npu.ko" 0 0 0644
