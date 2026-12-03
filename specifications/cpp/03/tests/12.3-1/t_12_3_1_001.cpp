#include <cassert>

struct A {
    int v;
    A(int x) : v(x) {}
    operator int() const { return v; }
};

int main() {
    A a(3);
    int i = a;
    assert(i == 3);
    A b = 4;
    assert(b.v == 4);
    return 0;
}
