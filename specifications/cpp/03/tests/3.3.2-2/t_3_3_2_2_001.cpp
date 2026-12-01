#include <cassert>

int twice(int value) {
    return value * 2;
}

int main() {
    assert(twice(3) == 6);
    return 0;
}
