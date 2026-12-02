#include <cassert>

int main() {
    int value = 100;
    signed char narrowed = value;
    assert(narrowed == 100);
    return 0;
}
