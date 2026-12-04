#include <cassert>

struct B { typedef int type; };
template <class T> struct A {
    typename T::type* p;
};

int main() {
    A<B> a;
    a.p = 0;
    assert(a.p == 0);
    return 0;
}
