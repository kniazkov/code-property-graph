#include <cassert>

struct X { int v; };
struct P {
    X* p;
    X* operator->() { return p; }
};

int main() {
    X x;
    x.v = 5;
    P q;
    q.p = &x;
    assert(q->v == 5);
    return 0;
}
