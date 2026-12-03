#include <cassert>

struct A { operator int() const { return 1; } };
int f(int) { return 1; }

int main() {
    A a;
    assert(f(a) == 1);
    return 0;
}
