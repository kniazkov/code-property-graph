#include <cassert>

template <class T> struct A {
    template <class U> int f(U) { return 1; }
};

template <class T> int g(A<T>* p) {
    return p->template f(0);
}

int main() {
    A<int> a;
    assert(g(&a) == 1);
    return 0;
}
