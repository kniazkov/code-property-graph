#include <cassert>

struct A {
    int v;
    A() : v(4) {}
};
A global;

int main() {
    A local;
    A* p = new A;
    assert(global.v == 4);
    assert(local.v == 4);
    assert(p->v == 4);
    delete p;
    return 0;
}
