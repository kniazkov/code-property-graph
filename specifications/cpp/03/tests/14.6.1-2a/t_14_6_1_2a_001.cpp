#include <cassert>

template <class T> struct Base { Base* p; };
template <class T> struct Derived : Base<T> {
    typename Derived::Base* q;
};

int main() {
    Derived<int> d;
    d.p = 0;
    d.q = 0;
    assert(d.p == 0);
    assert(d.q == 0);
    return 0;
}
