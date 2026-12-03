#include <cassert>

struct A {
    static int v;
    static int f() { return 1; }
};

int A::v = 2;

int main() {
    assert(A::v == 2);
    assert(A::f() == 1);
    return 0;
}
