#include <cassert>

class V { public: int v; };
class A { public: int a; static int s; enum { e }; };
class B : public A, public virtual V { };
class C : public A, public virtual V { };
class D : public B, public C { };

int A::s = 0;

int main() {
    D d;
    d.v = 1;
    d.s = 2;
    int i = d.e;
    assert(d.v == 1);
    assert(d.s == 2);
    assert(i == 0);
    return 0;
}
