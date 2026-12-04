#include <cassert>

struct B { typedef int type; };
template <class T> struct A { typename T::type v; };

int main() {
    A<B> a;
    a.v = 1;
    assert(a.v == 1);
    return 0;
}
