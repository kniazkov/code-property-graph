#include <cassert>

int f(int a, int b = 3) { return a + b; }

int main() {
    assert(f(1) == 4);
    assert(f(1, 2) == 3);
    return 0;
}
