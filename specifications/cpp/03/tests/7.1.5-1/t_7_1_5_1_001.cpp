#include <cassert>

int main() {
    unsigned long int x = 3;
    signed char c = -1;
    const volatile int v = 2;
    assert(x == 3);
    assert(c == -1);
    assert(v == 2);
    return 0;
}
