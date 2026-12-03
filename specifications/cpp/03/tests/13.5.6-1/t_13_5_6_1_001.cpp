#include <cassert>

struct T { int v; };
struct P {
    T* p;
    T* operator->() { return p; }
};

int main() {
    T t; t.v = 9;
    P q; q.p = &t;
    assert(q->v == 9);
    return 0;
}
