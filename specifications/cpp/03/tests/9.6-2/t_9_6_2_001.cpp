#include <cassert>

struct A { unsigned a : 3; unsigned : 0; unsigned b : 3; };

int main() {
    A x;
    x.a = 1;
    x.b = 2;
    assert(x.a == 1);
    assert(x.b == 2);
    return 0;
}
