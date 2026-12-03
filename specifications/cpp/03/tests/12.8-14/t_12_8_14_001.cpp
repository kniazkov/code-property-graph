#include <cassert>

struct A {
    int v;
    A(int x) : v(x) {}
    A(const A& o) : v(o.v) {}
};

int main() {
    A a(1);
    A b = a;
    assert(b.v == 1);
    assert(sizeof(A) == sizeof(int));
    return 0;
}
