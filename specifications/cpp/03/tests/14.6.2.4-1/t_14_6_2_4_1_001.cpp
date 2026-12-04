#include <cassert>

template <class T> struct A { A<T>* a; };

int main() {
    A<int> x;
    x.a = 0;
    assert(x.a == 0);
    return 0;
}
