#include <cassert>

int main() {
    struct L { int f() { return 2; } };
    L l;
    assert(l.f() == 2);
    return 0;
}
