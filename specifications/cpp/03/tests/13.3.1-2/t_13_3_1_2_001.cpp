#include <cassert>

struct X { int f(int) { return 1; } };
int f(int) { return 2; }

int main() {
    X x;
    assert(x.f(1) == 1);
    assert(f(1) == 2);
    return 0;
}
