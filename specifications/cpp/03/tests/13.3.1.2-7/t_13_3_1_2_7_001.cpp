#include <cassert>

struct A { operator int() const { return 2; } };

int main() {
    A a;
    int i = a + 3;
    assert(i == 5);
    return 0;
}
