#include <cassert>

struct X { int a; };
struct Y { int a; };

int main() {
    X x;
    Y y;
    x.a = 1;
    y.a = 2;
    assert(x.a + y.a == 3);
    return 0;
}
