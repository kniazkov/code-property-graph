#include <cassert>

template <class T> struct Base { };
template <class T> struct Derived : Base<int>, Base<char> {
    typename Derived::Base<double> d;
};

int main() {
    Derived<int> x;
    (void)x;
    assert(true);
    return 0;
}
