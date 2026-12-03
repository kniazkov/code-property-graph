#include <cassert>

struct A { static int f() { return 1; } };

int main() {
    assert(A::f() == 1);
    return 0;
}
