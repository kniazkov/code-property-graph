#include <cassert>

class A { public: int v; };
class B : public A { public: int v; };

int main() {
    B b;
    b.v = 2;
    b.A::v = 1;
    assert(b.v == 2);
    assert(b.A::v == 1);
    return 0;
}
