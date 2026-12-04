#include <cassert>

template <class T> struct A { static int s; };
template <class T> int A<T>::s = 0;

int main() {
    A<int> a;
    (void)a;
    assert(A<int>::s == 0);
    return 0;
}
