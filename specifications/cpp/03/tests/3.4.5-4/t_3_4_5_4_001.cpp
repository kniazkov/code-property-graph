#include <cassert>

struct A {
    int a;
};

struct B : virtual A { };
struct C : B { };
struct D : B { };
struct E : public C, public D { };

int main() {
    E e;
    e.A::a = 0;
    assert(e.A::a == 0);
    return 0;
}
