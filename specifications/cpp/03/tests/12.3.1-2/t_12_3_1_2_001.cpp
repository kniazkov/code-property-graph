#include <cassert>

struct Z {
    int v;
    explicit Z() : v(1) {}
    explicit Z(int x) : v(x) {}
};

int main() {
    Z a;
    Z b(4);
    Z c = Z(5);
    Z d = (Z)6;
    assert(a.v == 1);
    assert(b.v == 4);
    assert(c.v == 5);
    assert(d.v == 6);
    return 0;
}
