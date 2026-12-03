#include <cassert>

class X {
    int a;
    friend void set(X*, int);
public:
    X() : a(0) {}
    int get() const { return a; }
};
void set(X* p, int v) { p->a = v; }

int main() {
    X x;
    set(&x, 4);
    assert(x.get() == 4);
    return 0;
}
