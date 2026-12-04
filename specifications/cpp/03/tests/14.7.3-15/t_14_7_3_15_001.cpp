#include <cassert>

template <class T> struct X { static int x; };
template <class T> int X<T>::x = 0;
template <> int X<int>::x = 1;

int main() {
    assert(X<int>::x == 1);
    return 0;
}
