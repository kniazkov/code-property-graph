#include <cassert>

int main() {
    int a = 5;
    int b = 2;
    assert(a + b == 7);
    assert(a - b == 3);
    assert(a * b == 10);
    assert(a / b == 2);
    assert(a % b == 1);
    assert((a & b) == 0);
    assert((a | b) == 7);
    assert((a ^ b) == 7);
    return 0;
}
