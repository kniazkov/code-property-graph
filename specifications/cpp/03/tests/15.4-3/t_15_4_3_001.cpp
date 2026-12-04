#include <cassert>

struct B {
    virtual void f() throw(int, double) { }
    virtual ~B() { }
};
struct D : B {
    void f() throw(int) { }
};

int main() {
    D d;
    d.f();
    assert(true);
    return 0;
}
