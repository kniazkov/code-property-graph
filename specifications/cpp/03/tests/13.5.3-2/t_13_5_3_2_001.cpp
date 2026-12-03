#include <cassert>

struct B {
    int v;
    virtual B& operator=(const B& o) { v = o.v; return *this; }
};
struct D : B {
    D& operator=(const B& o) { v = o.v; return *this; }
};

int main() {
    D x; x.v = 1;
    D y; y.v = 2;
    B* p = &x;
    *p = y;
    assert(x.v == 2);
    return 0;
}
