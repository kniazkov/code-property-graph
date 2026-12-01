#include <cassert>
#include <typeinfo>

struct Base {
    virtual ~Base() {}
};

struct Derived : Base {};

int main() {
    Derived object;
    Base* base = &object;
    assert(typeid(*base) == typeid(Derived));
    return 0;
}
