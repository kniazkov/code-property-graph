#include <cassert>

struct B { virtual void f(int) { } };
struct D : B {
    template <class T> void f(T) { }
    void f(int i) { B::f(i); }
};

int main() {
    D d;
    B* p = &d;
    p->f(1);
    assert(true);
    return 0;
}
