/*
 * Corrects how Box64 (seen in 0.4.4) treats signals. Wine suspends threads with SIGUSR1, and the garbage collection of Mono
 * suspends all threads of a game each time, so both faults make games hang sooner or later. This library is loaded with
 * LD_PRELOAD in front of the C library.
 *
 * 1. Box64 leaves the handler of a fault with siglongjmp(emu->jmpbuf), if the handler of the emulated program has changed the
 *    registers. This also restores the signal mask from the moment when the thread began to run emulated code. Wine starts its
 *    threads with blocked signals, so after the first handled fault (for example a NullReferenceException of Mono) such a
 *    thread never again reacts to SIGUSR1, and the next garbage collection waits for it forever. Here the thread gets the mask
 *    of the interrupted code instead.
 *
 * 2. A signal can arrive while a thread holds one of the locks of Box64 itself. Box64 releases the lock during the handler
 *    then, although the data that it protects may be incomplete. And it does not even notice the lock if the signal comes
 *    inside of pthread_mutex_lock() or pthread_mutex_unlock(), so that a thread is suspended with the lock and all others wait
 *    for it forever. Here such a signal waits until the thread has released its locks.
 */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <errno.h>
#include <pthread.h>
#include <setjmp.h>
#include <signal.h>
#include <stddef.h>
#include <stdint.h>
#include <string.h>
#include <sys/syscall.h>
#include <ucontext.h>
#include <unistd.h>

#define EXPORT __attribute__((visibility("default")))
#define LIKELY(x) __builtin_expect(!!(x), 1)
#define BIT(signal) (1UL << ((signal) - 1))
#define SYNCHRONOUS_SIGNALS (BIT(SIGSEGV) | BIT(SIGBUS) | BIT(SIGILL) | BIT(SIGFPE) | BIT(SIGTRAP) | BIT(SIGABRT) | BIT(SIGSYS))

/* A handler that has not returned yet. */
struct frame {
    struct frame *outer;
    ucontext_t *context;
    /* Were already waiting when the signal of this handler came, so that they are blocked in its context. */
    unsigned long waiting;
};

#define THREAD_LOCAL static __thread __attribute__((tls_model("initial-exec")))
THREAD_LOCAL struct frame *volatile current;
/* The locks of Box64 that the thread has or is about to get. */
THREAD_LOCAL volatile int locks;
/* The signals that are blocked and pending until there are no locks any more. */
THREAD_LOCAL volatile unsigned long waiting;

static struct sigaction handlers[NSIG];
static int (*real_sigaction)(int, const struct sigaction *, struct sigaction *);
static void (*real_longjmp)(struct __jmp_buf_tag *, int) __attribute__((noreturn));
static int (*real_lock)(pthread_mutex_t *);
static int (*real_trylock)(pthread_mutex_t *);
static int (*real_unlock)(pthread_mutex_t *);

__attribute__((constructor)) static void init(void) {
    if (real_unlock) return;
    real_sigaction = dlsym(RTLD_NEXT, "sigaction");
    real_longjmp = dlsym(RTLD_NEXT, "__longjmp_chk");
    real_lock = dlsym(RTLD_NEXT, "pthread_mutex_lock");
    real_trylock = dlsym(RTLD_NEXT, "pthread_mutex_trylock");
    real_unlock = dlsym(RTLD_NEXT, "pthread_mutex_unlock");
}

static void change_mask(int how, unsigned long signals) {
    sigset_t set;
    sigemptyset(&set);
    set.__val[0] = signals;
    pthread_sigmask(how, &set, NULL);
}

/* Lets the thread get the signal once more, when it is unblocked. */
static int postpone(int signal, siginfo_t *info, ucontext_t *context) {
    int saved_errno = errno;
    change_mask(SIG_BLOCK, BIT(signal));
    int result = syscall(SYS_rt_tgsigqueueinfo, getpid(), gettid(), signal, info);
    if (result == 0) {
        context->uc_sigmask.__val[0] |= BIT(signal);
        waiting |= BIT(signal);
    }
    errno = saved_errno;
    return result == 0;
}

static void on_signal(int signal, siginfo_t *info, void *context) {
    if (locks > 0 && !(BIT(signal) & SYNCHRONOUS_SIGNALS) && postpone(signal, info, context)) return;

    struct frame frame = {current, context, waiting};
    current = &frame;
    handlers[signal].sa_sigaction(signal, info, context);
    current = frame.outer;
}

static void on_unlocked(void) {
    if (locks > 0) locks--;
    if (LIKELY(locks > 0 || !waiting)) return;

    unsigned long signals = waiting;
    waiting = 0;
    /* The handler of a fault releases the locks, too. When it returns, the signals must not be blocked again. */
    for (struct frame *frame = current; frame; frame = frame->outer) {
        frame->context->uc_sigmask.__val[0] &= ~(frame->waiting & signals);
        frame->waiting &= ~signals;
    }
    change_mask(SIG_UNBLOCK, signals);
}

EXPORT int sigaction(int signal, const struct sigaction *action, struct sigaction *old_action) {
    init();
    if (signal <= 0 || signal >= NSIG) return real_sigaction(signal, action, old_action);

    struct sigaction own_action, previous = handlers[signal];
    if (action && action->sa_handler != SIG_DFL && action->sa_handler != SIG_IGN) {
        own_action = *action;
        own_action.sa_sigaction = on_signal;
        handlers[signal] = *action;
        action = &own_action;
    }
    int result = real_sigaction(signal, action, old_action);
    if (result == 0 && old_action && old_action->sa_sigaction == on_signal) old_action->sa_sigaction = previous.sa_sigaction;
    return result;
}

/* All handlers run on the stack of the thread, and the buffer is in the function that called setjmp(). So the handlers with
   a lower address than the buffer are left. The outermost of them has interrupted the code that goes on now. */
EXPORT __attribute__((noreturn)) void __longjmp_chk(struct __jmp_buf_tag *buffer, int value) {
    init();
    const struct frame *left = NULL;
    while (current && (const char *)current < (const char *)buffer) {
        left = current;
        current = current->outer;
    }
    if (left) {
        buffer->__saved_mask = left->context->uc_sigmask;
        buffer->__mask_was_saved = 1;
    }
    real_longjmp(buffer, value);
}

/* The locks of the emulated programs come through the same functions, but they do not have this type. */
static int is_own(const pthread_mutex_t *mutex) {
    return (mutex->__data.__kind & 127) == PTHREAD_MUTEX_ERRORCHECK_NP;
}

static int lock(int (*function)(pthread_mutex_t *), pthread_mutex_t *mutex) {
    /* From here on, a signal can not know if the thread already has the lock. */
    locks++;
    int result = function(mutex);
    if (result) on_unlocked();
    return result;
}

EXPORT int pthread_mutex_lock(pthread_mutex_t *mutex) {
    if (!LIKELY(real_unlock)) init();
    return is_own(mutex) ? lock(real_lock, mutex) : real_lock(mutex);
}

EXPORT int pthread_mutex_trylock(pthread_mutex_t *mutex) {
    if (!LIKELY(real_unlock)) init();
    return is_own(mutex) ? lock(real_trylock, mutex) : real_trylock(mutex);
}

EXPORT int pthread_mutex_unlock(pthread_mutex_t *mutex) {
    if (!LIKELY(real_unlock)) init();
    if (!is_own(mutex)) return real_unlock(mutex);
    int result = real_unlock(mutex);
    if (result == 0) on_unlocked();
    return result;
}
