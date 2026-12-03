#include <cassert>

struct X { int f() { return 3; } };

int main() {
    X x;
    assert(x.f() == 3);
    return 0;
}
