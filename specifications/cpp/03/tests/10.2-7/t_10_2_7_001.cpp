#include <cassert>

class V { };
class A { };
class B : public A, public virtual V { };
class C : public A, public virtual V { };
class D : public B, public C { };

int main() {
    D d;
    V* pv = &d;
    assert(pv != 0);
    return 0;
}
