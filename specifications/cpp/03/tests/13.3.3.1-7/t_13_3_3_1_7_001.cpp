#include <cassert>

struct A {
    int v;
    A& operator=(const A& o) { v = o.v; return *this; }
};

int main() {
    A a;
    a.v = 1;
    A b;
    b.v = 2;
    b = a;
    assert(b.v == 1);
    return 0;
}
