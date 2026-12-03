#include <cassert>

struct A { int x; int y; };

int main() {
    A a = {1, 2};
    assert(a.x == 1);
    assert(a.y == 2);
    return 0;
}
