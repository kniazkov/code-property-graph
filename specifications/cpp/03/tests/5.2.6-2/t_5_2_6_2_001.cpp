#include <cassert>

int main() {
    int value = 3;
    int old = value--;
    assert(value == 2);
    assert(old == 3);
    return 0;
}
