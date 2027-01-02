/* Read-only capability inventory for choosing a desktop runtime on Android/Linux.
 * This is not a loader, emulator, sandbox bypass, or compatibility success test. */
#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <string.h>
#include <sys/utsname.h>
#include <unistd.h>

static void describe(const char *path) {
    int fd = open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) {
        printf("%s: unavailable (%s)\n", path, strerror(errno));
        return;
    }
    printf("%s: readable\n", path);
    close(fd);
}

int main(void) {
    struct utsname info;
    if (uname(&info) != 0) {
        perror("uname");
        return 1;
    }
    printf("Kernel: %s %s\nMachine: %s\nPage size: %ld\n", info.sysname, info.release, info.machine, sysconf(_SC_PAGESIZE));
#ifdef __ANDROID__
    printf("Build target: Android API %d\n", __ANDROID_API__);
#else
    puts("Build target: Linux host (not Android)");
#endif
    describe("/proc/self/ns/user");
    describe("/proc/self/ns/mnt");
    describe("/dev/kvm");
    describe("/dev/fuse");
    describe("/dev/dri/renderD128");
    describe("/dev/kgsl-3d0");
    describe("/dev/mali0");
    puts("Readability is not proof of usable namespaces, virtualization, or graphics acceleration.");
    return 0;
}
