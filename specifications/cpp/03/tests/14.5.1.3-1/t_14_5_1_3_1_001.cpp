#include <cassert>

template <class T> class X { public: static T s; };

template <class T> T X<T>::s = 0;

int main() {
    X<int>::s = 5;
    assert(X<int>::s == 5);
    return 0;
}
