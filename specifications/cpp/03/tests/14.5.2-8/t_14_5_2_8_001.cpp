#include <cassert>

struct A { operator int() const { return 1; } };
struct B : A { operator int() const { return 2; } };

int main() {
    B b;
    int x = b;
    assert(x == 2);
    return 0;
}
