#include <cassert>

template <class T> struct A {
    template <class U> U convert(U u) { return u; }
};

int main() {
    A<int> a;
    assert(a.convert(3) == 3);
    return 0;
}
