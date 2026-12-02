#include <cassert>

int add(int left, int right = 2) {
    return left + right;
}

int main() {
    assert(add(3) == 5);
    assert(add(3, 4) == 7);
    return 0;
}
