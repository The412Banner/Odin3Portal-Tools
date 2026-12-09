/* Separate process: enable unsigned PD for CDSP first, then open a stock module in it. */
#include <dlfcn.h>
#include <stdint.h>
#include <stdio.h>
struct unsigned_ctl { int domain, enable; };
typedef int (*sctl_t)(uint32_t, void *, uint32_t);
typedef int (*open_t)(const char *, uint64_t *);
typedef int (*close_t)(uint64_t);
int main(void) {
    void *lib = dlopen("/vendor/lib64/libcdsprpc.so", RTLD_NOW);
    if (!lib) { printf("dlopen failed: %s\n", dlerror()); return 2; }
    sctl_t sc = (sctl_t)dlsym(lib, "remote_session_control");
    open_t op = (open_t)dlsym(lib, "remote_handle64_open");
    close_t cl = (close_t)dlsym(lib, "remote_handle64_close");
    struct unsigned_ctl u = { 3, 1 };
    int s = sc(2, &u, sizeof u);
    uint64_t h = 0;
    int r = op("file:///libbenchmark_skel.so?benchmark_skel_handle_invoke&_modver=1.0&_dom=cdsp", &h);
    printf("unsigned PD: enable=%d open=%d", s, r);
    if (r == 0) printf(" close=%d", cl(h));
    printf("\n");
    return r == 0 ? 0 : 1;
}
