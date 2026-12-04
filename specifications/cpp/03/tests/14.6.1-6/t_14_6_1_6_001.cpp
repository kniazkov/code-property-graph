#include <cassert>

namespace N {
    class C { };
    template <class T> class B { public: void f(T); };
}

template <class C> void N::B<C>::f(C) {
    C b;
    (void)b;
}

int main() {
    N::B<int> b;
    b.f(1);
    assert(true);
    return 0;
}
