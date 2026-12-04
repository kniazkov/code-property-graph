#include <cassert>

template <class T> struct X { static T t; };
template <class T> T X<T>::t;

struct Y { int v; };

int main() {
    X<Y> x;
    x.t.v = 3;
    assert(x.t.v == 3);
    return 0;
}
