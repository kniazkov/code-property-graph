#include <cassert>

struct A { int f() { return 1; } };
struct B : A { };

int main() {
    B b;
    assert(b.f() == 1);
    return 0;
}
