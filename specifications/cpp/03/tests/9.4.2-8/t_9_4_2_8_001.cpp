#include <cassert>

struct A { static int v; };
int A::v = 4;

int main() {
    assert(A::v == 4);
    return 0;
}
