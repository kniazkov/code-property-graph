#include <cassert>

template <class T> struct A {
    T v;
    void f(T t) { v = t; }
};

int main() {
    A<int> a;
    a.f(3);
    assert(a.v == 3);
    return 0;
}
