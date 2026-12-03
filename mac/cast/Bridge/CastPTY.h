#include <sys/types.h>

pid_t cast_pty_open(int *master, const char *home, unsigned short columns, unsigned short rows);
int cast_pty_resize(int master, unsigned short columns, unsigned short rows);
int cast_pty_exited(pid_t pid);
void cast_pty_stop(pid_t pid, int master);
