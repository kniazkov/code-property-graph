#include <cassert>

struct A { virtual int f() { return 1; } };

int main() {
    A a;
    assert(a.f() == 1);
    return 0;
}
