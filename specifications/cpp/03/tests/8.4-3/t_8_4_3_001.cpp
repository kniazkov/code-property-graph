#include <cassert>

struct A {
    int v;
    A() : v(3) {}
};

int main() {
    A a;
    assert(a.v == 3);
    return 0;
}
