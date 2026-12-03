#include <cassert>

struct X {
    int v;
    X& operator--() { --v; return *this; }
    X operator--(int) { X old = *this; --v; return old; }
};

int main() {
    X a; a.v = 3;
    --a;
    assert(a.v == 2);
    X b = a--;
    assert(b.v == 2);
    assert(a.v == 1);
    return 0;
}
