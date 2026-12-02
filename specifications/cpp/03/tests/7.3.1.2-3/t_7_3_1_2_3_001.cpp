#include <cassert>

namespace A {
    class X {
        friend int peek(const X&);
        int v;
    public:
        X() : v(7) {}
    };
    int peek(const X& x) { return x.v; }
}

int main() {
    A::X x;
    assert(A::peek(x) == 7);
    return 0;
}
