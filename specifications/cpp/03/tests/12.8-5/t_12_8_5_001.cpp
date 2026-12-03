#include <cassert>

struct A {
    int v;
    A() : v(0) {}
    A(const A& o) : v(o.v) {}
};
struct B { A a; };

int main() {
    B x;
    x.a.v = 4;
    const B& r = x;
    B y = r;
    assert(y.a.v == 4);
    return 0;
}
