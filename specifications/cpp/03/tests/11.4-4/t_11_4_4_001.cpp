#include <cassert>

class Y;
class X {
public:
    int foo(int) { return 1; }
    int foo(char) { return 2; }
    int touch(Y*);
};
class Y {
    int v;
    friend int X::foo(int);
    friend int X::touch(Y*);
public:
    Y() : v(9) {}
};
int X::touch(Y* p) { return p->v; }

int main() {
    X x;
    Y y;
    assert(x.foo(1) == 1);
    assert(x.touch(&y) == 9);
    return 0;
}
