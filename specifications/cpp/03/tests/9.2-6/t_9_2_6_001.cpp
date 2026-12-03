#include <cassert>

struct A { int v; };

int main() {
    A a;
    a.v = 1;
    assert(a.v == 1);
    return 0;
}
