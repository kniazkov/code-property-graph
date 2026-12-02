#include <cassert>

struct Base {
    int value;
};

struct Derived : Base {};

int main() {
    Derived object;
    object.value = 9;
    Derived* derived = &object;
    Base* base = derived;
    assert(base == static_cast<Base*>(&object));
    assert(base->value == 9);
    return 0;
}
