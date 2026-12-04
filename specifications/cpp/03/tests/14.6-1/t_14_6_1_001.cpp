#include <cassert>

template <class T> struct A {
    T v;
    int n;
};

int main() {
    A<int> a;
    a.v = 1;
    a.n = 2;
    assert(a.v == 1);
    assert(a.n == 2);
    return 0;
}
