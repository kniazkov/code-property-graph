#include <cassert>

template <class T> struct A {
    friend void f(A<T>*) { }
};

int main() {
    A<int> a;
    f(&a);
    assert(true);
    return 0;
}
