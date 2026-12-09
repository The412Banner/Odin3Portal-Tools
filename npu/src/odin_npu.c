// SPDX-License-Identifier: GPL-2.0
/*
 * odin_npu - turn on the Hexagon NPU (CDSP) of the AYN Odin 3 Portal at runtime.
 *
 * The stock bootloader applies the Qualcomm partial-goods mask (0x9040 on CQ8725S)
 * and writes status = "no" into /soc/remoteproc-cdsp@32300000 of the live device tree.
 * The CDSP firmware and the qcom_q6v5_pas driver are still on the device. This module
 * sets the node's status to "okay" and registers its platform device, so the stock
 * driver loads the firmware through TrustZone and starts the CDSP.
 *
 * Built without kernel headers: only the four kernel functions below are used. Their
 * symbol CRCs, the struct module layout and the kCFI hash live in kmi_odin3portal.S.
 * There is no exit function on purpose: the node's status points into this module, so
 * it must never be unloaded.
 */

struct property {
	char *name;
	int length;
	void *value;
	struct property *next;
};
struct device_node;
struct platform_device;

extern int _printk(const char *fmt, ...);
extern struct device_node *of_find_node_opts_by_path(const char *path, const char **opts);
extern struct property *of_find_property(const struct device_node *np, const char *name, int *lenp);
extern struct platform_device *of_platform_device_create(struct device_node *np,
							 const char *bus_id, void *parent);

#define CDSP_NODE "/soc/remoteproc-cdsp@32300000"
#define KERN_ERR "\0013"
#define KERN_INFO "\0016"

static char status_okay[] = "okay";

static int same_str(const char *a, const char *b)
{
	while (*a && *a == *b) {
		a++;
		b++;
	}
	return *a == *b;
}

int __attribute__((section(".init.text"), used)) odin_npu_init(void)
{
	struct device_node *np;
	struct property *status;
	struct platform_device *pdev;
	void *old_value;
	int old_length;
	int len = 0;

	np = of_find_node_opts_by_path(CDSP_NODE, 0);
	if (!np) {
		_printk(KERN_ERR "odin_npu: %s not found\n", CDSP_NODE);
		return -19; /* -ENODEV */
	}

	status = of_find_property(np, "status", &len);
	if (!status || !status->value) {
		/* no status property = node already enabled, its device exists */
		_printk(KERN_INFO "odin_npu: CDSP node has no status, already enabled\n");
		return -17; /* -EEXIST */
	}
	if (same_str(status->value, "okay") || same_str(status->value, "ok")) {
		/* never register a second device for the same node */
		_printk(KERN_INFO "odin_npu: CDSP node already okay, nothing to do\n");
		return -17; /* -EEXIST */
	}

	old_value = status->value;
	old_length = status->length;
	status->value = status_okay;
	status->length = sizeof(status_okay);

	pdev = of_platform_device_create(np, 0, 0);
	if (!pdev) {
		/* put the old status back: this module is about to be unloaded */
		status->value = old_value;
		status->length = old_length;
		_printk(KERN_ERR "odin_npu: could not create the CDSP device\n");
		return -5; /* -EIO */
	}

	_printk(KERN_INFO "odin_npu: CDSP device created, the stock remoteproc driver boots it\n");
	return 0;
}
