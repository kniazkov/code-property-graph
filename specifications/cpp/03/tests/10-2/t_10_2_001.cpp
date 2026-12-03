#include <cassert>

class Base { public: int a; };
class Derived : public Base { public: int b; };

int main() {
    Derived d;
    d.a = 1;
    d.b = 2;
    assert(d.a + d.b == 3);
    return 0;
}
