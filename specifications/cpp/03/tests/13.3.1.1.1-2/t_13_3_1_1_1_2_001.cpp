#include <cassert>

struct X { int f(int a) { return a + 1; } };

int main() {
    X x;
    assert(x.f(2) == 3);
    return 0;
}
