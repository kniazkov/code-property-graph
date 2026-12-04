#include <cassert>

template <class T> class A { public: int v; };
template <> class A<int> { public: long v; };

int main() {
    A<int> a;
    a.v = 1;
    assert(a.v == 1);
    return 0;
}
