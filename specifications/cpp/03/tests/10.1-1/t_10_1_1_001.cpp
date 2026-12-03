#include <cassert>

class A { public: int a; };
class B { public: int b; };
class C { public: int c; };
class D : public A, public B, public C { };

int main() {
    D d;
    d.a = 1;
    d.b = 2;
    d.c = 3;
    assert(d.a + d.b + d.c == 6);
    return 0;
}
