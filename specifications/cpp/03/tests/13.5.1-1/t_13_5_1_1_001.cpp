#include <cassert>

struct A {
    int v;
    A operator-() const { A r; r.v = -v; return r; }
};

int main() {
    A a;
    a.v = 4;
    A b = -a;
    assert(b.v == -4);
    return 0;
}
