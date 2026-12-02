#include <cassert>

struct A {
    int v;
    A() : v(0) {}
    A& operator=(const A& other) { v = other.v; return *this; }
};

int main() {
    A a, b;
    b.v = 4;
    a = b;
    assert(a.v == 4);
    return 0;
}
