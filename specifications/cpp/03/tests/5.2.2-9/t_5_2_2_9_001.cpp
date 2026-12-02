#include <cassert>

int factorial(int value) {
    return value <= 1 ? 1 : value * factorial(value - 1);
}

int main() {
    assert(factorial(4) == 24);
    return 0;
}
