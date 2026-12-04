#include <cassert>

template <class T> struct A { A* p; };

int main() {
    A<int> a;
    a.p = 0;
    assert(a.p == 0);
    return 0;
}
