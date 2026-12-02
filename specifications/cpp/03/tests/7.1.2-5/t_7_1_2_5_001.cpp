#include <cassert>

struct B {
    virtual int f() { return 1; }
};

struct D : B {
    int f() { return 2; }
};

int main() {
    D d;
    B* p = &d;
    assert(p->f() == 2);
    return 0;
}
