#include <cassert>

class A { public: int a; };
class B { public: int b; };
class C : public A, public B { };

int main() {
    C c;
    c.a = 1;
    c.b = 2;
    assert(c.a + c.b == 3);
    return 0;
}
