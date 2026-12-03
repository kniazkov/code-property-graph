#include <cassert>

int called = 0;
struct B {
    virtual int f() { return 1; }
    B() { called = f(); }
};
struct D : B {
    int f() { return 2; }
};

int main() {
    D d;
    (void)d;
    assert(called == 1);
    return 0;
}
