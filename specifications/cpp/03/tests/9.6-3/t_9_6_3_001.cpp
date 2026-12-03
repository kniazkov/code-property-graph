#include <cassert>

struct A { unsigned a : 4; };

int main() {
    A x;
    x.a = 9;
    assert(x.a == 9);
    return 0;
}
