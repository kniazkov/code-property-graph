#include <cassert>

class A {
    class B { public: int v; };
    friend class X;
};
class X {
    A::B member;
public:
    X() : member() { member.v = 3; }
    int get() const { return member.v; }
};

int main() {
    X x;
    assert(x.get() == 3);
    return 0;
}
