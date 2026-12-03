#include <cassert>

struct X {
    int v;
    X() : v(0) {}
    X(const X& o, int) : v(o.v + 1) {}
};

int main() {
    X a;
    a.v = 3;
    X b = a;
    assert(b.v == 3);
    return 0;
}
