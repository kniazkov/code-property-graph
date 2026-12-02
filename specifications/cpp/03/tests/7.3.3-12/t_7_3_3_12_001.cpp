#include <cassert>

struct B {
    virtual int f(int) { return 1; }
    virtual int f(char) { return 2; }
};

struct D : B {
    using B::f;
    int f(int) { return 3; }
};

int main() {
    D d;
    assert(d.f(1) == 3);
    assert(d.f('a') == 2);
    return 0;
}
