#include <jni.h>
#include <signal.h>
#include <sys/syscall.h>
#include <unistd.h>

JNIEXPORT jboolean JNICALL
Java_com_winlator_core_Signals_setBlocked(JNIEnv *env, jclass obj, jint signal, jboolean blocked) {
    sigset_t signals, oldSignals;
    sigemptyset(&signals);
    sigaddset(&signals, signal);
    pthread_sigmask(blocked ? SIG_BLOCK : SIG_UNBLOCK, &signals, &oldSignals);
    return sigismember(&oldSignals, signal) == 1;
}

JNIEXPORT void JNICALL
Java_com_winlator_core_Signals_sendToMainThread(JNIEnv *env, jclass obj, jint pid, jint signal) {
    syscall(__NR_tgkill, pid, pid, signal);
}
