#include <cassert>

template <class T> struct A { void f(); };

class C {
    template <class T> friend void A<T>::f();
};

template <class T> void A<T>::f() { }

int main() {
    A<int> a;
    a.f();
    assert(true);
    return 0;
}
