#include <cassert>

class A { public: int f() { return 1; } };
class B { public: int f() { return 2; } };
class C : public A, public B {
public:
    int g() { return A::f() + B::f(); }
};

int main() {
    C c;
    assert(c.g() == 3);
    return 0;
}
