#include <cassert>

template <class T> struct A { class B; };

template <class T> class A<T>::B { public: int v; };

int main() {
    A<int>::B b;
    b.v = 1;
    assert(b.v == 1);
    return 0;
}
