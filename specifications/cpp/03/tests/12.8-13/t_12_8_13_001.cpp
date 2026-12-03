#include <cassert>

struct A { int v; };
struct B { A a; int n; };

int main() {
    B x;
    x.a.v = 3;
    x.n = 4;
    B y;
    y = x;
    assert(y.a.v == 3);
    assert(y.n == 4);
    return 0;
}
