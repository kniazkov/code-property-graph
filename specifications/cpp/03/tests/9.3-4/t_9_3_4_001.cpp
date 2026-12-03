#include <cassert>

struct A { int f() { return 5; } };

int main() {
    A a;
    assert(a.f() == 5);
    return 0;
}
