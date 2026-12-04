#include <cassert>

class A {
    template <class T> friend class B;
};

template <class T> class B { public: int v; };

int main() {
    B<int> b;
    b.v = 1;
    assert(b.v == 1);
    return 0;
}
