#include <cassert>

struct X { int a; };

int main() {
    X x;
    x.a = 3;
    assert(x.a == 3);
    return 0;
}
