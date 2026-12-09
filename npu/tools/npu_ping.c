/* Asks the CDSP (NPU) to open a code module via FastRPC; success = the DSP loaded and ran it. */
#include <dlfcn.h>
#include <stdint.h>
#include <stdio.h>
typedef int (*open_t)(const char *, uint64_t *);
typedef int (*close_t)(uint64_t);
int main(int argc, char **argv) {
    const char *uri = argc > 1 ? argv[1]
        : "file:///libbenchmark_skel.so?benchmark_skel_handle_invoke&_modver=1.0&_dom=cdsp";
    void *lib = dlopen("/vendor/lib64/libcdsprpc.so", RTLD_NOW);
    if (!lib) { printf("dlopen failed: %s\n", dlerror()); return 2; }
    open_t op = (open_t)dlsym(lib, "remote_handle64_open");
    close_t cl = (close_t)dlsym(lib, "remote_handle64_close");
    if (!op || !cl) { printf("symbols missing\n"); return 3; }
    uint64_t h = 0;
    int r = op(uri, &h);
    printf("remote_handle64_open(%s) = %d (0x%x), handle=0x%llx\n", uri, r, r, (unsigned long long)h);
    if (r == 0) printf("close = %d\n", cl(h));
    return r == 0 ? 0 : 1;
}
