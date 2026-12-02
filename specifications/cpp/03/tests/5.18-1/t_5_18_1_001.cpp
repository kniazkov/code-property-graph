#include <cassert>

int main() {
    int a = 1, b = 2;
    int r = (a = 3, b = 4, a + b);
    assert(r == 7);
    (a, b) = 5;
    assert(b == 5);
    return 0;
}
