#include <cassert>

struct A { };
struct B : A { };
struct C : B { };
int f(A*) { return 1; }
int f(B*) { return 2; }

int main() {
    C c;
    C* p = &c;
    assert(f(p) == 2);
    return 0;
}
