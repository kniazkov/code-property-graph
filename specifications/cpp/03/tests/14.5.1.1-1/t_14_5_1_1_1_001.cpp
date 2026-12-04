#include <cassert>

template <class T> struct A {
    T v;
    T get();
};

template <class T> T A<T>::get() { return v; }

int main() {
    A<int> a;
    a.v = 5;
    assert(a.get() == 5);
    return 0;
}
