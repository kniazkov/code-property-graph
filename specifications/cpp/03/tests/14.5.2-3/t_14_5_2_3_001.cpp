#include <cassert>

template <class T> struct A {
    template <class C> void g(C) { }
    virtual void f() { }
};

int main() {
    A<int> a;
    a.g(1);
    assert(true);
    return 0;
}
