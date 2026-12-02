#include <cassert>

struct X { int a; };

int main() {
    int X::* p = &X::a;
    X x;
    x.*p = 2;
    assert(x.a == 2);
    return 0;
}
