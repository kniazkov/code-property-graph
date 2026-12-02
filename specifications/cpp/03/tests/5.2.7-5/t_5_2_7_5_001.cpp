#include <cassert>

struct Base {
    virtual ~Base() {}
};

struct Derived : Base {};

int main() {
    Derived object;
    Derived* derived = &object;
    Base* base = dynamic_cast<Base*>(derived);
    assert(base == static_cast<Base*>(derived));
    return 0;
}
