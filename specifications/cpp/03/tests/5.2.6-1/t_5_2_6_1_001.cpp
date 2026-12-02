#include <cassert>

int main() {
    int value = 1;
    int old = value++;
    assert(value == 2);
    assert(old == 1);
    return 0;
}
