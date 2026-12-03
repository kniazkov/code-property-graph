#include <cassert>

struct A {
    int v;
    A() : v(0) {}
    A(int x) : v(x) {}
};
struct S { A a; int n; };

int main() {
    S s = { 4, 7 };
    assert(s.a.v == 4);
    assert(s.n == 7);
    S t = { A(2) };
    assert(t.a.v == 2);
    assert(t.n == 0);
    return 0;
}
