#include <cassert>

struct X {
    int f() { return 1; }
};

int main() {
    X x;
    assert(x.f() == 1);
    assert(X().f() == 1);
    return 0;
}
