#include <cassert>

struct B {
    virtual int f() { return 1; }
};
struct D : B {
    int f() { return 2; }
    int g() { return B::f(); }
};

int main() {
    D d;
    B* p = &d;
    assert(p->f() == 2);
    assert(d.g() == 1);
    return 0;
}
