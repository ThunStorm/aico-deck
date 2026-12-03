#include "CastPTY.h"
#include <fcntl.h>
#include <libproc.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <sys/ioctl.h>
#include <sys/wait.h>
#include <unistd.h>
#include <util.h>
#include <errno.h>

int cast_pty_resize(int master, unsigned short columns, unsigned short rows) {
    struct winsize size = { .ws_row = rows, .ws_col = columns };
    return ioctl(master, TIOCSWINSZ, &size);
}

int cast_pty_exited(pid_t pid) {
    siginfo_t info = { 0 };
    return waitid(P_PID, (id_t)pid, &info, WEXITED | WNOHANG | WNOWAIT) == 0 && info.si_pid == pid;
}

void cast_pty_stop(pid_t pid, int master) {
    // Keep the session leader unreaped while addressing its session and group.
    kill(-pid, SIGSTOP);
    kill(pid, SIGSTOP);
    int bytes = proc_listallpids(NULL, 0) * (int)sizeof(pid_t) * 2;
    pid_t *processes = bytes > 0 ? malloc((size_t)bytes) : NULL;
    if (processes) {
        int count = proc_listallpids(processes, bytes);
        for (int index = 0; index < count; index++) {
            pid_t child = processes[index];
            if (child > 0 && getsid(child) == pid) kill(child, SIGKILL);
        }
        free(processes);
    }
    kill(-pid, SIGKILL);
    kill(pid, SIGKILL);
    close(master);
    while (waitpid(pid, NULL, 0) < 0 && errno == EINTR) {}
}

pid_t cast_pty_open(int *master, const char *home, unsigned short columns, unsigned short rows) {
    if (getuid() == 0 || geteuid() != getuid() || getegid() != getgid()) return -1;
    char home_env[4096];
    if (snprintf(home_env, sizeof(home_env), "HOME=%s", home) >= (int)sizeof(home_env)) return -1;
    char *argv[] = { "bash", "--noprofile", "--norc", "-i", "+m", NULL };
    char *env[] = { home_env, "PATH=/usr/bin:/bin:/usr/sbin:/sbin", "TERM=dumb",
        "LANG=en_US.UTF-8", "HISTFILE=/dev/null", "PS1=aico$ ", NULL };
    struct winsize size = { .ws_row = rows, .ws_col = columns };
    pid_t pid = forkpty(master, NULL, NULL, &size);
    if (pid == 0) {
        signal(SIGPIPE, SIG_DFL);
        if (chdir(home) != 0) _exit(126);
        execve("/bin/bash", argv, env);
        _exit(127);
    }
    if (pid > 0 && (fcntl(*master, F_SETFD, FD_CLOEXEC) < 0 ||
        fcntl(*master, F_SETFL, O_NONBLOCK) < 0)) {
        cast_pty_stop(pid, *master);
        return -1;
    }
    return pid;
}
