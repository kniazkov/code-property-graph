#include <cassert>

template <class T> struct Base { typedef T type; };
template <class T> struct D : Base<T> {
    using typename Base<T>::type;
};

int main() {
    D<int>::type x = 3;
    assert(x == 3);
    return 0;
}
