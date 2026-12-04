#include <cassert>

template <int i> struct X { int v; };
template <class T> struct Y { T v; };

int main() {
    X<(1 > 2)> a;
    a.v = 1;
    Y< X<1> > b;
    b.v.v = 2;
    assert(a.v == 1);
    assert(b.v.v == 2);
    return 0;
}
