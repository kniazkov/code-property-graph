#include <cassert>

template <class T> struct A {
    template <class T2> struct B { int v; };
    template <class T2> struct B<T2*> { long v; };
};

int main() {
    A<char>::B<int*> a;
    a.v = 1;
    assert(a.v == 1);
    return 0;
}
