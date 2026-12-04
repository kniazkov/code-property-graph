#include <cassert>

class X {
    template <class T> friend struct A;
    class Y { public: int v; };
};

template <class T> struct A { X::Y ab; };

int main() {
    A<int> a;
    a.ab.v = 1;
    assert(a.ab.v == 1);
    return 0;
}
