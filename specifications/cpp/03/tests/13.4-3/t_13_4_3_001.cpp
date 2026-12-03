#include <cassert>

struct X { int f(int x) { return x; } };

int main() {
    int (X::*p)(int) = &X::f;
    X x;
    assert((x.*p)(3) == 3);
    return 0;
}
