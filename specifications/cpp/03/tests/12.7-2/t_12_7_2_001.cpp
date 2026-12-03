#include <cassert>

struct A {
    int v;
    A() : v(1) {}
};
struct B : A {
    int get() { return static_cast<A*>(this)->v; }
};

int main() {
    B b;
    assert(b.get() == 1);
    return 0;
}
