#include <cassert>

int main() {
    struct L { int v; };
    L l;
    l.v = 3;
    assert(l.v == 3);
    return 0;
}
