#include <cassert>

template <class T> struct A { virtual void f() { } };

int main() {
    A<int> a;
    a.f();
    assert(true);
    return 0;
}
