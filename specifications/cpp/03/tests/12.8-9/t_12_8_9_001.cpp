#include <cassert>

struct X {
    int v;
    X() : v(0) {}
    X& operator=(const X& o) { v = o.v; return *this; }
};

int main() {
    X a;
    a.v = 4;
    X b;
    b = a;
    assert(b.v == 4);
    return 0;
}
