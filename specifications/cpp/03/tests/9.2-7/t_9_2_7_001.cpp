#include <cassert>

struct A {
    A() {}
    virtual int f() = 0;
};

struct B : A {
    int f() { return 1; }
};

int main() {
    B b;
    assert(b.f() == 1);
    return 0;
}
