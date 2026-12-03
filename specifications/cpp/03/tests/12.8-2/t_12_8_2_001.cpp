#include <cassert>

struct X {
    int v;
    X(int x) : v(x) {}
    X(const X& o, int = 1) : v(o.v + 1) {}
};

int main() {
    X a(1);
    X b(a, 0);
    X c = b;
    assert(b.v == 2);
    assert(c.v == 3);
    return 0;
}
