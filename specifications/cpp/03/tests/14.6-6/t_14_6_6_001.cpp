#include <cassert>

template <class T> struct A {
    typedef int B;
    B b;
    typename A::B g() { return B(); }
};

int main() {
    A<int> a;
    a.b = 1;
    assert(a.g() == 0);
    return 0;
}
