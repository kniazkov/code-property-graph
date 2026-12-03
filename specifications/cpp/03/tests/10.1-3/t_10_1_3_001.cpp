#include <cassert>

class L { public: int next; };
class A : public L { };
class B : public L { };
class C : public A, public B { };

int main() {
    C c;
    c.A::next = 1;
    c.B::next = 2;
    assert(c.A::next == 1);
    assert(c.B::next == 2);
    return 0;
}
