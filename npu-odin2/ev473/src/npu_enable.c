// SPDX-License-Identifier: GPL-2.0
/* Adapted from The412Banner/Odin3Portal-Tools, npu-odin2/src/npu_enable.c.
 * Only for the Odin2 Portal EV1.0.0.473. One attempt per boot.
 * The launcher verifies firmware, SoC, board and kernel before insmod.
 */
#include <linux/module.h>
#include <linux/of.h>
#include <linux/of_platform.h>
#include <linux/platform_device.h>
#include <linux/slab.h>
#define NODE "/soc/remoteproc-cdsp@32300000"

static int __init odin473_init(void)
{
    struct device_node *np;
    struct property *prop;
    struct platform_device *pdev;
    char *old, *enabled;
    int len = 0, rc = -ENODEV;

    np = of_find_node_opts_by_path(NODE, NULL);
    if (!np) return -ENODEV;
    if (!of_device_is_compatible(np, "qcom,kalama-cdsp-pas")) goto done;
    pdev = of_find_device_by_node(np);
    if (pdev) {
        put_device(&pdev->dev);
        rc = -EEXIST;
        goto done;
    }
    prop = of_find_property(np, "status", &len);
    if (!prop || len != 3) goto done;
    old = READ_ONCE(prop->value);
    if (!old || old[0] != 'n' || old[1] != 'o' || old[2]) goto done;

    /* Android common 5.15 accepts both "ok" and "okay". Keep length = 3.
     * OF readers can retain a value pointer. Once published this tiny copy
     * belongs to the live tree until reboot, even on rollback, like a dead
     * property. Do not leave a pointer to module data on init failure. */
    enabled = kstrdup("ok", GFP_KERNEL);
    if (!enabled) { rc = -ENOMEM; goto done; }
    if (cmpxchg(&prop->value, (void *)old, (void *)enabled) != old) {
        kfree(enabled);
        rc = -EBUSY;
        goto done;
    }
    pdev = of_platform_device_create(np, NULL, NULL);
    if (!pdev) {
        if (cmpxchg(&prop->value, (void *)enabled, (void *)old) == enabled)
            pr_err("odin473: CDSP creation failed, status restored\n");
        else
            pr_err("odin473: concurrent status change, reboot required\n");
        rc = -EIO;
        goto done;
    }
    pr_info("odin473: CDSP device registered, verify remoteproc state\n");
    rc = 0;
done:
    of_node_put(np);
    return rc;
}
module_init(odin473_init);
/* No module_exit: lifetime of the platform device is the current boot. */
MODULE_LICENSE("GPL");
MODULE_DESCRIPTION("Odin 2 Portal EV1.0.0.473 CDSP platform registration");
