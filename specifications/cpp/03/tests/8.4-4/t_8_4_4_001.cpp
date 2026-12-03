#include <cassert>

struct A { int f() const { return 1; } };

int main() {
    const A a;
    assert(a.f() == 1);
    return 0;
}
