#include <cassert>

struct X {
    mutable int v;
    X() : v(0) {}
};

int main() {
    const X x;
    x.v = 5;
    assert(x.v == 5);
    return 0;
}
