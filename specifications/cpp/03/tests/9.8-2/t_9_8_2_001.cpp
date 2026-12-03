#include <cassert>

int main() {
    struct L {
        int v;
        int f() { return v; }
    };
    L l;
    l.v = 2;
    assert(l.f() == 2);
    return 0;
}
