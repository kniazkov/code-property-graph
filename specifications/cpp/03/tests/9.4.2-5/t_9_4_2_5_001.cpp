#include <cassert>

struct A { static int v; };
int A::v = 1;

int main() {
    assert(A::v == 1);
    return 0;
}
