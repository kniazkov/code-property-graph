#include <cassert>

struct A { int v; };
struct B : A { };
int f(A) { return 1; }
int f(B) { return 2; }

int main() {
    B b;
    assert(f(b) == 2);
    return 0;
}
