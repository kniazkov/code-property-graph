#include <cassert>

int twice(int value) {
    return 2 * value;
}

int main() {
    assert(twice(3) == 6);
    return 0;
}
