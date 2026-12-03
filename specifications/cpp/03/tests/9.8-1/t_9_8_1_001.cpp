#include <cassert>

int g = 5;

int main() {
    struct L {
        int f() { return g; }
    };
    L l;
    assert(l.f() == 5);
    return 0;
}
