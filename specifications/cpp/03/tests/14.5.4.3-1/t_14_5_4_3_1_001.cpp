#include <cassert>

template <class T, int I> struct A { void f() { } };
template <class T> struct A<T, 2> { void g() { } };

int main() {
    A<char, 2> a;
    a.g();
    assert(true);
    return 0;
}
