#include <cassert>

struct B { };
struct D : B { };
struct Base { virtual B* f() { return 0; } };
struct Derived : Base { D* f() { return 0; } };

int main() {
    Derived d;
    Base* p = &d;
    assert(p->f() == 0);
    return 0;
}
