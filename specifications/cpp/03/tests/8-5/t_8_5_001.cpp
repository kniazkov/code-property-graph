#include <cassert>

struct A { static int v; };
int A::v = 3;

int main() {
    assert(A::v == 3);
    return 0;
}
