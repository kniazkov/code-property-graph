#include <cassert>

namespace N {
    template <class T> void f(T) { }
    struct A {
        friend void f<>(int);
    };
}

int main() {
    N::A a;
    N::f(1);
    assert(true);
    return 0;
}
