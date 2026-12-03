#include <cassert>

struct A { static int v; };
int A::v = 2;

int main() {
    assert(A::v == 2);
    return 0;
}
