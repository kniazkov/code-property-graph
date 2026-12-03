#include <cassert>

struct A { int v; };
struct B { A a; int n; };

int main() {
    B x;
    x.a.v = 1;
    x.n = 2;
    B y;
    y = x;
    assert(y.a.v == 1);
    assert(y.n == 2);
    return 0;
}
