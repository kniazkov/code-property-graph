#include <cassert>

struct A {
    int f() { return sizeof(A); }
};

int main() {
    A a;
    assert(a.f() == sizeof(A));
    return 0;
}
