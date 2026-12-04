#include <cassert>

template <class T> struct A {
    template <class U> int f(U) { return 1; }
};

int main() {
    A<int> a;
    assert(a.template f(0) == 1);
    return 0;
}
