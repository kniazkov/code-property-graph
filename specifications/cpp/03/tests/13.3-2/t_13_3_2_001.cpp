#include <cassert>

struct X {
    int v;
    X(int x) : v(x) {}
};
int add(int a, int b) { return a + b; }

int main() {
    X x(3);
    assert(add(1, 2) == 3);
    assert(x.v == 3);
    return 0;
}
