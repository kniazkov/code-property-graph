#include <cassert>

struct A {
    static int f() { return 1; }
    int g() { return 2; }
};

int main() {
    A a;
    assert(A::f() == 1);
    assert(a.g() == 2);
    return 0;
}
