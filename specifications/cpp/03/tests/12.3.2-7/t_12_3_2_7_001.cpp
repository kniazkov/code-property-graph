#include <cassert>

struct X {
    int v;
    X(int x) : v(x) {}
    operator int() const { return v; }
};

int main() {
    X x(2);
    int i = x;
    assert(i == 2);
    return 0;
}
