#include <cassert>

struct C { int v; };

int main() {
    int C::* a = &C::v;
    int C::* b = &C::v;
    assert(a == b);
    return 0;
}
