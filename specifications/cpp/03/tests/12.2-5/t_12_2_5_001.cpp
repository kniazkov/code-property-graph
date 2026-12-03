#include <cassert>

struct A {
    int v;
    A(int x) : v(x) {}
};

int main() {
    const A& r = A(7);
    assert(r.v == 7);
    return 0;
}
