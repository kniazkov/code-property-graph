#include <cassert>

template <class T> struct A {
    T v;
    T* p;
    T a[2];
};

int main() {
    A<int> a;
    a.v = 1;
    a.p = &a.v;
    a.a[0] = 2;
    assert(*a.p == 1);
    assert(a.a[0] == 2);
    return 0;
}
