#include <cassert>

struct T { int v; };

int main() {
    T t = { 1 };
    T u(t);
    assert(u.v == 1);
    T* pt = &t;
    const T* pu = &u;
    assert(pt == &t);
    assert(pu == &u);
    return 0;
}
