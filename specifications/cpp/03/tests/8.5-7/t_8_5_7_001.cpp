#include <cassert>

struct A { int v; };

int main() {
    A a = A();
    assert(a.v == 0);
    return 0;
}
