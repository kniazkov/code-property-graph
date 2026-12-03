#include <cassert>

struct X {
    int f() { return 1; }
    int f() const { return 2; }
};

int main() {
    X x;
    const X c;
    assert(x.f() == 1);
    assert(c.f() == 2);
    return 0;
}
