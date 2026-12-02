#include <cassert>

int main() {
    const int a = 1;
    volatile int b = 2;
    const volatile int c = 3;
    assert(a == 1 && b == 2 && c == 3);
    return 0;
}
