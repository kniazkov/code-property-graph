#include <cassert>

struct Base {
    virtual ~Base() {}
};

struct Derived : Base {};

int main() {
    Derived object;
    Base& base = object;
    Derived& derived = dynamic_cast<Derived&>(base);
    assert(&derived == &object);
    return 0;
}
