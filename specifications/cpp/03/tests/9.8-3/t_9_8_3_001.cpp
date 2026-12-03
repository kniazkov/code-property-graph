#include <cassert>

int main() {
    struct X { struct Y; };
    struct X::Y { int v; };
    X::Y y;
    y.v = 1;
    assert(y.v == 1);
    return 0;
}
