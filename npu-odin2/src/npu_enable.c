// SPDX-License-Identifier: GPL-2.0
/*
 * AYN Odin 2 Portal (QCS8550, kernel 5.15.123-android13-8): the bootloader marks the
 * NSP/CDSP node "no" at every boot, while the CDSP firmware and the stock qcom_q6v5_pas
 * driver are still on the device. This module changes the in-memory status to "okay"
 * and creates the platform device, so the stock driver binds to it. The run script
 * starts the processor afterwards. Nothing is written to storage. The module must stay
 * loaded: the new status string lives in its data.
 * Same method as on the Odin 3 Portal and the Pocket FIT (idea: yantalibal-null/Nexagon-sm8750).
 * Kernel log prefix: "npu_enable:".
 */
#include <linux/delay.h>
#include <linux/kernel.h>
#include <linux/module.h>
#include <linux/of.h>
#include <linux/of_platform.h>
#include <linux/platform_device.h>

#define NODE "/soc/remoteproc-cdsp@32300000"

static char new_status[] = "okay";

static int __init npu_enable_init(void)
{
	struct device_node *np;
	struct property *prop;
	struct platform_device *pdev;
	int len = 0;

	pr_info("npu_enable: start\n");
	np = of_find_node_opts_by_path(NODE, NULL);
	if (!np) {
		pr_err("npu_enable: node " NODE " not found\n");
		return -ENODEV;
	}
	prop = of_find_property(np, "status", &len);
	if (!prop) {
		pr_err("npu_enable: no status property, nothing changed\n");
		return -ENOENT;
	}
	pr_info("npu_enable: status was \"%s\" (len %d), setting \"okay\"\n",
		(const char *)prop->value, len);
	prop->value = new_status;
	prop->length = sizeof(new_status);
	msleep(300);
	pr_info("npu_enable: creating the platform device\n");
	msleep(300);
	pdev = of_platform_device_create(np, NULL, NULL);
	pr_info("npu_enable: platform device %s\n", pdev ? "created" : "NOT created");
	return pdev ? 0 : -EIO;
}

static void __exit npu_enable_exit(void)
{
	pr_info("npu_enable: unloaded\n");
}

module_init(npu_enable_init);
module_exit(npu_enable_exit);
MODULE_LICENSE("GPL");
MODULE_DESCRIPTION("Odin 2 Portal: make the CDSP/NSP node available");
