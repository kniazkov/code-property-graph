#include <cassert>

struct S { S(int) {} };

int main() {
    int a = 1;
    S y((int)a);
    (void)y;
    assert(a == 1);
    return 0;
}
