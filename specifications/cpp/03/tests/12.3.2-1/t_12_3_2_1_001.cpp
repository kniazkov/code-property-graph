#include <cassert>

struct X {
    int v;
    X(int x) : v(x) {}
    operator int() const { return v; }
};

int main() {
    X x(8);
    int i = x;
    assert(i == 8);
    return 0;
}
