# Install-time check: only for the AYN Odin 3 chip on its stock kernel.
[ "$(getprop ro.soc.model)" = "CQ8725S" ] || abort "! Not an AYN Odin 3 (CQ8725S) - not installed"
ui_print "- Odin NPU: the NPU turns on about 10 s after each boot"
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/npu-on.sh" 0 0 0755
set_perm "$MODPATH/enable_cdsp_own.ko" 0 0 0644
