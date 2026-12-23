/* Starts Pocket HL2 inside this process using the bundled Java runtime, so Windows shows one program with its own name and icon. */
#define UNICODE
#define _WIN32_WINNT 0x0A00
#include <windows.h>
#include <mmsystem.h>
#include <stdio.h>
#include <jni.h>

typedef jint (JNICALL *Create)(JavaVM **, void **, void *);

static void fail(const wchar_t *s) { MessageBoxW(NULL, s, L"Pocket HL2", MB_ICONERROR); }

static void JNICALL awake(JNIEnv *e, jclass c, jboolean on) {
    /* Called from the same Java thread each time, which is what this Windows call needs. */
    SetThreadExecutionState(ES_CONTINUOUS | (on ? ES_SYSTEM_REQUIRED | ES_DISPLAY_REQUIRED : 0));
}

static DWORD WINAPI run(LPVOID arg) {
    HMODULE jvm = LoadLibraryExW(L"runtime\\bin\\server\\jvm.dll", NULL, LOAD_WITH_ALTERED_SEARCH_PATH);
    Create create = jvm ? (Create) (void *) GetProcAddress(jvm, "JNI_CreateJavaVM") : NULL;
    if (!create) { fail(L"The runtime folder is missing or damaged. Install Pocket HL2 again."); return 1; }
    JavaVMOption o[10]; int n = 0; memset(o, 0, sizeof o);
    o[n++].optionString = "-Djava.class.path=PocketHL2.jar";
    o[n++].optionString = "-Djava.net.preferIPv4Stack=true"; /* the radio speaks only IPv4 */
    o[n++].optionString = "-Xmx512m";
    o[n++].optionString = "-Xms96m";
    o[n++].optionString = "-XX:MaxGCPauseMillis=10";
    o[n++].optionString = "-XX:-UsePerfData";
    o[n++].optionString = "-Xrs";               /* Windows ends the program normally at sign-out */
    o[n++].optionString = "--enable-native-access=ALL-UNNAMED";
    JavaVMInitArgs a; memset(&a, 0, sizeof a); a.version = JNI_VERSION_10; a.nOptions = n; a.options = o; a.ignoreUnrecognized = JNI_TRUE;
    JavaVM *vm; JNIEnv *e;
    if (create(&vm, (void **) &e, &a) != JNI_OK) { fail(L"Pocket HL2 could not start its Java runtime."); return 1; }
    jclass sys = (*e)->FindClass(e, "app/pockethl2/desktop/Sys");
    if (sys) { JNINativeMethod m = {"awake0", "(Z)V", (void *) awake}; (*e)->RegisterNatives(e, sys, &m, 1); }
    (*e)->ExceptionClear(e);
    jclass main = (*e)->FindClass(e, "app/pockethl2/desktop/Main");
    jmethodID id = main ? (*e)->GetStaticMethodID(e, main, "main", "([Ljava/lang/String;)V") : NULL;
    if (!id) { fail(L"PocketHL2.jar is missing or damaged. Install Pocket HL2 again."); return 1; }
    int demo = wcsstr(GetCommandLineW(), L"--demo") != NULL;
    jobjectArray args = (*e)->NewObjectArray(e, demo, (*e)->FindClass(e, "java/lang/String"), demo ? (*e)->NewStringUTF(e, "--demo") : NULL);
    (*e)->CallStaticVoidMethod(e, main, id, args);
    if ((*e)->ExceptionCheck(e)) { fail(L"Pocket HL2 stopped while starting. Details are in %APPDATA%\\PocketHL2\\errors.txt"); return 1; }
    (*vm)->DestroyJavaVM(vm); /* returns when the last window is gone */
    return 0;
}

int WINAPI WinMain(HINSTANCE h, HINSTANCE p, LPSTR cmd, int show) {
    for (int i = 0;; i++) {
        HANDLE m = CreateMutexW(NULL, FALSE, L"PocketHL2.running");
        if (GetLastError() != ERROR_ALREADY_EXISTS) break;
        CloseHandle(m);
        HWND w = FindWindowW(L"SunAwtFrame", L"Pocket HL2");
        if (w && IsWindowVisible(w)) { if (IsIconic(w)) ShowWindow(w, SW_RESTORE); SetForegroundWindow(w); return 0; } /* already open */
        if (i > 80) return 0;
        Sleep(100); /* the last one is still starting or closing */
    }
    wchar_t dir[MAX_PATH]; GetModuleFileNameW(NULL, dir, MAX_PATH); wchar_t *s = wcsrchr(dir, L'\\'); if (s) *s = 0; SetCurrentDirectoryW(dir);
    /* Radio audio needs 1 ms timing, including while the window is covered or minimized. */
    timeBeginPeriod(1);
    PROCESS_POWER_THROTTLING_STATE t = {PROCESS_POWER_THROTTLING_CURRENT_VERSION, PROCESS_POWER_THROTTLING_EXECUTION_SPEED | 0x4 /* IGNORE_TIMER_RESOLUTION */, 0};
    SetProcessInformation(GetCurrentProcess(), ProcessPowerThrottling, &t, sizeof t);
    SetPriorityClass(GetCurrentProcess(), ABOVE_NORMAL_PRIORITY_CLASS);
    HANDLE th = CreateThread(NULL, 8 << 20, run, NULL, STACK_SIZE_PARAM_IS_A_RESERVATION, NULL);
    WaitForSingleObject(th, INFINITE);
    DWORD rc = 1; GetExitCodeThread(th, &rc); return rc;
}
