#include <cassert>

class A { public: int f() { return 5; } };
class B : public A { public: using A::f; };

int main() {
    B b;
    assert(b.f() == 5);
    return 0;
}
