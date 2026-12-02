#include <cassert>

struct Base {
    int value;
};

struct Derived : Base {};

int main() {
    int Derived::* derived = &Derived::value;
    int Base::* base = static_cast<int Base::*>(derived);
    Derived object;
    object.value = 5;
    assert(object.*base == 5);
    return 0;
}
