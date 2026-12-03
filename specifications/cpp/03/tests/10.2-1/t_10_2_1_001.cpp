#include <cassert>

class A { public: int v; };
class B : public A { };

int main() {
    B b;
    b.v = 3;
    assert(b.v == 3);
    return 0;
}
