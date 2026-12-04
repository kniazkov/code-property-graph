#include <cassert>
#include <csetjmp>

jmp_buf buf;

void jump() { longjmp(buf, 1); }

int main() {
    if (setjmp(buf) == 0) {
        jump();
    }
    assert(true);
    return 0;
}
