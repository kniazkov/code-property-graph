#include <cassert>

struct A { int v; A(int x) : v(x) {} };
int f(A a) { return a.v; }

int main() {
    assert(f(3) == 3);
    return 0;
}
