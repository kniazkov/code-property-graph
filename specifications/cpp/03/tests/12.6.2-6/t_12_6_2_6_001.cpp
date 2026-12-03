#include <cassert>

int built = 0;
struct V { V() { ++built; } };
struct A : virtual V { A() {} };
struct B : virtual V { B() {} };
struct C : A, B { C() {} };

int main() {
    C c;
    (void)c;
    assert(built == 1);
    return 0;
}
