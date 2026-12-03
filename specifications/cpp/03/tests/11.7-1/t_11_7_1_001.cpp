#include <cassert>

class W { public: int f() { return 1; } };
class A : private virtual W { };
class B : public virtual W { };
class C : public A, public B {
public:
    int g() { return W::f(); }
};

int main() {
    C c;
    assert(c.g() == 1);
    return 0;
}
