#include <cassert>

struct A {
    int f() { static int n = 0; return ++n; }
};

int main() {
    A a;
    assert(a.f() == 1);
    assert(a.f() == 2);
    return 0;
}
