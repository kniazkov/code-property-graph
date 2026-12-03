#include <cassert>

struct A { static int v; };
int A::v = 0;

int main() {
    A a, b;
    a.v = 5;
    assert(b.v == 5);
    return 0;
}
