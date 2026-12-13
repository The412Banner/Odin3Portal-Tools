# Install-time check: only for the AYN Odin 2 Portal chip.
[ "$(getprop ro.soc.model)" = "QCS8550" ] || abort "! Not an AYN Odin 2 Portal (QCS8550) - not installed"
ui_print "- Odin 2 Portal NPU: the NPU turns on about 10 s after each boot"
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/npu-on.sh" 0 0 0755
set_perm "$MODPATH/npu_enable.ko" 0 0 0644
