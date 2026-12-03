#include <cassert>

struct S { operator int() const { return 2; } };
int f(double x) { return (int)x; }

int main() {
    S s;
    assert(f(s) == 2);
    return 0;
}
