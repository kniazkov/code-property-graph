#include <cassert>
#include <cstdarg>
#include <csetjmp>

int main() {
    va_list ap;
    (void)ap;
    jmp_buf b;
    (void)b;
    assert(true);
    return 0;
}
