#include <cassert>

template <class T> struct X { X<T>* p; };

int main() {
    X<int> x;
    x.p = 0;
    assert(x.p == 0);
    return 0;
}
