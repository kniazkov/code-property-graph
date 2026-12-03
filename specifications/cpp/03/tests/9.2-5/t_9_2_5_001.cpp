#include <cassert>

struct A {
    int v;
    A() : v(2) {}
};

int main() {
    A a;
    assert(a.v == 2);
    return 0;
}
