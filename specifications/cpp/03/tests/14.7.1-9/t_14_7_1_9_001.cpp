#include <cassert>

template <class T> struct A { void f() { } void g() { } };

int main() {
    A<int> a;
    a.f();
    assert(true);
    return 0;
}
