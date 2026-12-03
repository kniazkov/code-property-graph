#include <cassert>

struct A {
    int x;
    int f() { return 1; }
    typedef int T;
};

int main() {
    A a;
    a.x = 2;
    assert(a.x == 2);
    assert(a.f() == 1);
    A::T t = 3;
    assert(t == 3);
    return 0;
}
