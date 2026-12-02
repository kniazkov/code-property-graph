#include <cassert>

int main() {
    unsigned int value = 1u << 3;
    assert(value == 8u);
    return 0;
}
