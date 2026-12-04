#include <cassert>

template <class T> struct A {
    friend int f(A<T>*) { return 1; }
};

int main() {
    A<int> a;
    assert(f(&a) == 1);
    return 0;
}
