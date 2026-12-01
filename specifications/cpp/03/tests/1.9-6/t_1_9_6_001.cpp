#include <cassert>

int main() {
    volatile int value = 0;
    value = 1;
    assert(value == 1);
    return 0;
}
