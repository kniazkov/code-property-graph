#include <cassert>

struct A { unsigned a : 3; unsigned b : 5; };

int main() {
    A x;
    x.a = 5;
    x.b = 17;
    assert(x.a == 5);
    assert(x.b == 17);
    return 0;
}
