#include <cassert>

class A {
    typedef int I;
    I f();
    static I x;
public:
    static int get() { return x; }
};
A::I A::f() { return 3; }
A::I A::x = 4;

int main() {
    A a;
    assert(a.get() == 4);
    return 0;
}
