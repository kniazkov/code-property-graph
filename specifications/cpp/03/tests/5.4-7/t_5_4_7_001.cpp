#include <cassert>

struct Base {};
struct Derived : private Base {};

int main() {
    Derived object;
    Base* base = (Base*)&object;
    assert(base != 0);
    return 0;
}
