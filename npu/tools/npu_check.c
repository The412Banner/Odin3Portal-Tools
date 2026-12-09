/* Odin NPU check: asks the running CDSP (Hexagon NPU) for its capabilities over FastRPC,
 * then opens a stock code module in a signed and in an unsigned process (apps use unsigned). */
#include <dlfcn.h>
#include <stdint.h>
#include <stdio.h>
struct cap { uint32_t domain, attribute_id, capability; };
struct unsigned_ctl { int domain, enable; };
typedef int (*hctl_t)(uint32_t, void *, uint32_t);
typedef int (*open_t)(const char *, uint64_t *);
typedef int (*close_t)(uint64_t);
static const char *names[] = { "DOMAIN_SUPPORT", "UNSIGNED_PD_SUPPORT", "HVX_SUPPORT_64B", "HVX_SUPPORT_128B",
  "VTCM_PAGE", "VTCM_COUNT", "ARCH_VER", "HMX_SUPPORT_DEPTH", "HMX_SUPPORT_SPATIAL", "ASYNC_FASTRPC_SUPPORT",
  "STATUS_NOTIFICATION_SUPPORT", "MCID_MULTICAST", "EXTENDED_SESSION_SUPPORT" };
int main(void) {
    void *lib = dlopen("/vendor/lib64/libcdsprpc.so", RTLD_NOW);
    if (!lib) { printf("dlopen failed: %s\n", dlerror()); return 2; }
    hctl_t handle_control = (hctl_t)dlsym(lib, "remote_handle_control");
    hctl_t session_control = (hctl_t)dlsym(lib, "remote_session_control");
    open_t op = (open_t)dlsym(lib, "remote_handle64_open");
    close_t cl = (close_t)dlsym(lib, "remote_handle64_close");
    if (!handle_control || !session_control || !op || !cl) { printf("symbols missing\n"); return 3; }
    printf("== CDSP capabilities (reported by the running DSP)\n");
    for (uint32_t a = 0; a < sizeof(names) / sizeof(names[0]); a++) {
        struct cap c = { 3 /* CDSP */, a, 0 };
        int r = handle_control(2 /* DSPRPC_GET_DSP_INFO */, &c, sizeof c);
        printf("  %-28s rc=%d value=%u (0x%x)\n", names[a], r, c.capability, c.capability);
    }
    const char *uri = "file:///libbenchmark_skel.so?benchmark_skel_handle_invoke&_modver=1.0&_dom=cdsp";
    uint64_t h = 0;
    int r = op(uri, &h);
    printf("== signed process: open=%d", r);
    if (r == 0) printf(" close=%d", cl(h));
    printf("\n");
    struct unsigned_ctl u = { 3, 1 };
    int s = session_control(2 /* DSPRPC_CONTROL_UNSIGNED_MODULE */, &u, sizeof u);
    printf("== unsigned process (what apps use): enable=%d\n", s);
    return r == 0 ? 0 : 1;
}
