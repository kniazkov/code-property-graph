#include <cassert>

struct A {
    int v;
    A operator+(const A& o) const {
        A r;
        r.v = v + o.v;
        return r;
    }
};

int main() {
    A a;
    a.v = 1;
    A b;
    b.v = 2;
    A c = a + b;
    assert(c.v == 3);
    return 0;
}
