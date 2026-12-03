#include <cassert>

struct X {
    static int v;
    static int f() { return v; }
};

int X::v = 4;

int main() {
    assert(X::f() == 4);
    return 0;
}
