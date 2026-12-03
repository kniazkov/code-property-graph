#include <cassert>

struct X { int f() { return 1; } };
int g() { return 2; }

int main() {
    X x;
    assert(x.f() == 1);
    assert(g() == 2);
    return 0;
}
