#include <cassert>

template <class T> struct A { int n[sizeof(T)]; };

int main() {
    A<int> a;
    a.n[0] = 1;
    assert(a.n[0] == 1);
    return 0;
}
