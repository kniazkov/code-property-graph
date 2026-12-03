#include <cassert>

struct A { operator int() const { return 3; } };

int main() {
    A a;
    assert(a + 2 == 5);
    return 0;
}
