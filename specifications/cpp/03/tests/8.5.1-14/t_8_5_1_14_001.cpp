#include <cassert>

struct A { int x; int y; };
static A a = { 1, 2 };

int main() {
    assert(a.x == 1);
    assert(a.y == 2);
    return 0;
}
