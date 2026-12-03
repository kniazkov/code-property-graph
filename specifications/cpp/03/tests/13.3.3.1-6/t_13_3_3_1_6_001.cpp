#include <cassert>

struct A { int v; };
struct B : A { };

int f(A a) { return a.v; }

int main() {
    B b;
    b.v = 3;
    assert(f(b) == 3);
    return 0;
}
