#include <cassert>

struct A {
    int v;
    A() : v(7) {}
};

int main() {
    A a;
    assert(a.v == 7);
    return 0;
}
