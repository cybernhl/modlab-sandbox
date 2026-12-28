#include <dlfcn.h>
#include <jni.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define SHIM_EXPORT __attribute__((visibility("default")))

#define SHADOWHOOK_VERSION_STR "2.0.1"

#define SHADOWHOOK_ERRNO_OK 0
#define SHADOWHOOK_ERRNO_PENDING 1
#define SHADOWHOOK_ERRNO_UNINIT 2
#define SHADOWHOOK_ERRNO_INVALID_ARG 3
#define SHADOWHOOK_ERRNO_INIT_ERRNO 7
#define SHADOWHOOK_ERRNO_NOT_FOUND 37
#define SHADOWHOOK_ERRNO_NOT_SUPPORT 38
#define SHADOWHOOK_ERRNO_DISABLED 45

static _Atomic int g_mode = 0;
static _Atomic bool g_debuggable = false;
static _Atomic bool g_recordable = false;
static _Atomic bool g_disabled = true;
static _Thread_local int g_last_errno = SHADOWHOOK_ERRNO_UNINIT;

static void *fail_hook(void **orig_addr) {
    if (orig_addr != NULL) *orig_addr = NULL;
    g_last_errno = SHADOWHOOK_ERRNO_UNINIT;
    return NULL;
}

static int fail_unhook(void) {
    g_last_errno = SHADOWHOOK_ERRNO_UNINIT;
    return SHADOWHOOK_ERRNO_UNINIT;
}

SHIM_EXPORT const char *shadowhook_get_version(void) { return SHADOWHOOK_VERSION_STR; }

SHIM_EXPORT int shadowhook_init(int mode, bool debuggable) {
    atomic_store_explicit(&g_mode, mode, memory_order_relaxed);
    atomic_store_explicit(&g_debuggable, debuggable, memory_order_relaxed);
    g_last_errno = SHADOWHOOK_ERRNO_INIT_ERRNO;
    return SHADOWHOOK_ERRNO_INIT_ERRNO;
}

SHIM_EXPORT int shadowhook_get_init_errno(void) { return SHADOWHOOK_ERRNO_INIT_ERRNO; }
SHIM_EXPORT int shadowhook_get_mode(void) { return atomic_load_explicit(&g_mode, memory_order_relaxed); }

SHIM_EXPORT bool shadowhook_get_debuggable(void) {
    return atomic_load_explicit(&g_debuggable, memory_order_relaxed);
}

SHIM_EXPORT void shadowhook_set_debuggable(bool debuggable) {
    atomic_store_explicit(&g_debuggable, debuggable, memory_order_relaxed);
}

SHIM_EXPORT bool shadowhook_get_recordable(void) {
    return atomic_load_explicit(&g_recordable, memory_order_relaxed);
}

SHIM_EXPORT void shadowhook_set_recordable(bool recordable) {
    atomic_store_explicit(&g_recordable, recordable, memory_order_relaxed);
}

SHIM_EXPORT bool shadowhook_get_disable(void) {
    return atomic_load_explicit(&g_disabled, memory_order_relaxed);
}

SHIM_EXPORT void shadowhook_set_disable(bool disable) {
    atomic_store_explicit(&g_disabled, disable, memory_order_relaxed);
}

SHIM_EXPORT int shadowhook_get_errno(void) { return g_last_errno; }

SHIM_EXPORT const char *shadowhook_to_errmsg(int error_number) {
    switch (error_number) {
        case SHADOWHOOK_ERRNO_OK:
            return "OK";
        case SHADOWHOOK_ERRNO_PENDING:
            return "Pending task";
        case SHADOWHOOK_ERRNO_UNINIT:
            return "Not initialized";
        case SHADOWHOOK_ERRNO_INVALID_ARG:
            return "Invalid argument";
        case SHADOWHOOK_ERRNO_INIT_ERRNO:
            return "Init failed";
        case SHADOWHOOK_ERRNO_NOT_FOUND:
            return "Not found";
        case SHADOWHOOK_ERRNO_NOT_SUPPORT:
            return "Not supported";
        case SHADOWHOOK_ERRNO_DISABLED:
            return "Disabled";
        default:
            return "Unknown error";
    }
}

/* Hook & unhook (ShadowHook 1.x / 2.x) */
SHIM_EXPORT void *shadowhook_hook_func_addr(void *func_addr, void *new_addr, void **orig_addr) {
    (void)func_addr;
    (void)new_addr;
    return fail_hook(orig_addr);
}

SHIM_EXPORT void *shadowhook_hook_func_addr_2(
    void *func_addr, void *new_addr, void **orig_addr, uint32_t flags, ...) {
    (void)func_addr;
    (void)new_addr;
    (void)flags;
    return fail_hook(orig_addr);
}

SHIM_EXPORT void *shadowhook_hook_sym_addr(void *sym_addr, void *new_addr, void **orig_addr) {
    (void)sym_addr;
    (void)new_addr;
    return fail_hook(orig_addr);
}

SHIM_EXPORT void *shadowhook_hook_sym_addr_2(
    void *sym_addr, void *new_addr, void **orig_addr, uint32_t flags, ...) {
    (void)sym_addr;
    (void)new_addr;
    (void)flags;
    return fail_hook(orig_addr);
}

SHIM_EXPORT void *shadowhook_hook_sym_name(
    const char *lib_name, const char *sym_name, void *new_addr, void **orig_addr) {
    (void)lib_name;
    (void)sym_name;
    (void)new_addr;
    return fail_hook(orig_addr);
}

SHIM_EXPORT void *shadowhook_hook_sym_name_2(
    const char *lib_name, const char *sym_name, void *new_addr, void **orig_addr, uint32_t flags) {
    (void)lib_name;
    (void)sym_name;
    (void)new_addr;
    (void)flags;
    return fail_hook(orig_addr);
}

SHIM_EXPORT void *shadowhook_hook_sym_name_callback(
    const char *lib_name, const char *sym_name, void *new_addr, void **orig_addr,
    void *hooked, void *hooked_arg) {
    (void)lib_name;
    (void)sym_name;
    (void)new_addr;
    (void)hooked;
    (void)hooked_arg;
    return fail_hook(orig_addr);
}

SHIM_EXPORT void *shadowhook_hook_sym_name_callback_2(
    const char *lib_name, const char *sym_name, void *new_addr, void **orig_addr,
    uint32_t flags, void *hooked, void *hooked_arg) {
    (void)lib_name;
    (void)sym_name;
    (void)new_addr;
    (void)flags;
    (void)hooked;
    (void)hooked_arg;
    return fail_hook(orig_addr);
}

SHIM_EXPORT int shadowhook_unhook(void *stub) {
    (void)stub;
    return fail_unhook();
}

/* Intercept & unintercept (ShadowHook 2.x) */
SHIM_EXPORT void *shadowhook_intercept_instr_addr(
    void *instr_addr, void *pre, void *data, uint32_t flags, ...) {
    (void)instr_addr;
    (void)pre;
    (void)data;
    (void)flags;
    return fail_hook(NULL);
}

SHIM_EXPORT void *shadowhook_intercept_func_addr(
    void *func_addr, void *pre, void *data, uint32_t flags, ...) {
    (void)func_addr;
    (void)pre;
    (void)data;
    (void)flags;
    return fail_hook(NULL);
}

SHIM_EXPORT void *shadowhook_intercept_sym_addr(
    void *sym_addr, void *pre, void *data, uint32_t flags, ...) {
    (void)sym_addr;
    (void)pre;
    (void)data;
    (void)flags;
    return fail_hook(NULL);
}

SHIM_EXPORT void *shadowhook_intercept_sym_name(
    const char *lib_name, const char *sym_name, void *pre, void *data, uint32_t flags) {
    (void)lib_name;
    (void)sym_name;
    (void)pre;
    (void)data;
    (void)flags;
    return fail_hook(NULL);
}

SHIM_EXPORT void *shadowhook_intercept_sym_name_callback(
    const char *lib_name, const char *sym_name, void *pre, void *data,
    uint32_t flags, void *intercepted, void *intercepted_arg) {
    (void)lib_name;
    (void)sym_name;
    (void)pre;
    (void)data;
    (void)flags;
    (void)intercepted;
    (void)intercepted_arg;
    return fail_hook(NULL);
}

SHIM_EXPORT int shadowhook_unintercept(void *stub) {
    (void)stub;
    return fail_unhook();
}

/* Records */
SHIM_EXPORT char *shadowhook_get_records(uint32_t item_flags) {
    (void)item_flags;
    return NULL;
}

SHIM_EXPORT void shadowhook_dump_records(int fd, uint32_t item_flags) {
    (void)fd;
    (void)item_flags;
}

/* Standard dlfcn passthrough */
SHIM_EXPORT void *shadowhook_dlopen(const char *lib_name) {
    return (lib_name != NULL) ? dlopen(lib_name, RTLD_NOW) : NULL;
}

SHIM_EXPORT void shadowhook_dlclose(void *handle) {
    if (handle != NULL) dlclose(handle);
}

SHIM_EXPORT void *shadowhook_dlsym(void *handle, const char *sym_name) {
    return (handle != NULL && sym_name != NULL) ? dlsym(handle, sym_name) : NULL;
}

SHIM_EXPORT void *shadowhook_dlsym_dynsym(void *handle, const char *sym_name) {
    return shadowhook_dlsym(handle, sym_name);
}

SHIM_EXPORT void *shadowhook_dlsym_symtab(void *handle, const char *sym_name) {
    return shadowhook_dlsym(handle, sym_name);
}

/* DL init/fini & legacy dlopen callbacks */
SHIM_EXPORT int shadowhook_register_dl_init_callback(void *pre, void *post, void *data) {
    (void)pre; (void)post; (void)data;
    g_last_errno = SHADOWHOOK_ERRNO_UNINIT;
    return -1;
}

SHIM_EXPORT int shadowhook_unregister_dl_init_callback(void *pre, void *post, void *data) {
    (void)pre; (void)post; (void)data;
    return -1;
}

SHIM_EXPORT int shadowhook_register_dl_fini_callback(void *pre, void *post, void *data) {
    (void)pre; (void)post; (void)data;
    g_last_errno = SHADOWHOOK_ERRNO_UNINIT;
    return -1;
}

SHIM_EXPORT int shadowhook_unregister_dl_fini_callback(void *pre, void *post, void *data) {
    (void)pre; (void)post; (void)data;
    return -1;
}

SHIM_EXPORT int shadowhook_add_dlopen_callback(void *pre, void *post, void *data) {
    (void)pre; (void)post; (void)data;
    return -1;
}

SHIM_EXPORT int shadowhook_del_dlopen_callback(void *pre, void *post, void *data) {
    (void)pre; (void)post; (void)data;
    return -1;
}

/* Internal proxy helpers */
SHIM_EXPORT void *shadowhook_get_prev_func(void *func) { (void)func; return NULL; }
SHIM_EXPORT void shadowhook_pop_stack(void *return_address) { (void)return_address; }
SHIM_EXPORT void shadowhook_allow_reentrant(void *return_address) { (void)return_address; }
SHIM_EXPORT void shadowhook_disallow_reentrant(void *return_address) { (void)return_address; }
SHIM_EXPORT void *shadowhook_get_return_address(void) { return NULL; }

/* JNI entry & com.bytedance.shadowhook.ShadowHook native stubs */
SHIM_EXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)vm; (void)reserved;
    return JNI_VERSION_1_6;
}

#define SH_JNI(ret, name) SHIM_EXPORT ret JNICALL Java_com_bytedance_shadowhook_ShadowHook_##name

SH_JNI(jstring, nativeGetVersion)(JNIEnv *e, jclass c) {
    (void)c; return (*e)->NewStringUTF(e, shadowhook_get_version());
}
SH_JNI(jint, nativeInit)(JNIEnv *e, jclass c, jint m, jboolean d) {
    (void)e; (void)c; return shadowhook_init((int)m, d != JNI_FALSE);
}
SH_JNI(jint, nativeGetInitErrno)(JNIEnv *e, jclass c) {
    (void)e; (void)c; return shadowhook_get_init_errno();
}
SH_JNI(jint, nativeGetMode)(JNIEnv *e, jclass c) {
    (void)e; (void)c; return shadowhook_get_mode();
}
SH_JNI(jboolean, nativeGetDebuggable)(JNIEnv *e, jclass c) {
    (void)e; (void)c; return shadowhook_get_debuggable() ? JNI_TRUE : JNI_FALSE;
}
SH_JNI(void, nativeSetDebuggable)(JNIEnv *e, jclass c, jboolean d) {
    (void)e; (void)c; shadowhook_set_debuggable(d != JNI_FALSE);
}
SH_JNI(jboolean, nativeGetRecordable)(JNIEnv *e, jclass c) {
    (void)e; (void)c; return shadowhook_get_recordable() ? JNI_TRUE : JNI_FALSE;
}
SH_JNI(void, nativeSetRecordable)(JNIEnv *e, jclass c, jboolean r) {
    (void)e; (void)c; shadowhook_set_recordable(r != JNI_FALSE);
}
SH_JNI(jboolean, nativeGetDisable)(JNIEnv *e, jclass c) {
    (void)e; (void)c; return shadowhook_get_disable() ? JNI_TRUE : JNI_FALSE;
}
SH_JNI(void, nativeSetDisable)(JNIEnv *e, jclass c, jboolean d) {
    (void)e; (void)c; shadowhook_set_disable(d != JNI_FALSE);
}
SH_JNI(jstring, nativeToErrmsg)(JNIEnv *e, jclass c, jint err) {
    (void)c; return (*e)->NewStringUTF(e, shadowhook_to_errmsg((int)err));
}
SH_JNI(jstring, nativeGetRecords)(JNIEnv *e, jclass c, jint flags) {
    (void)e; (void)c; (void)flags; return NULL;
}
SH_JNI(jstring, nativeGetArch)(JNIEnv *e, jclass c) {
    (void)c; return (*e)->NewStringUTF(e, "arm64");
}
