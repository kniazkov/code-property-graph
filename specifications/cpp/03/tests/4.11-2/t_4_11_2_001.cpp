#include <cassert>

struct Base {
    int value;
};

struct Derived : Base {};

int main() {
    int Base::* base_member = &Base::value;
    int Derived::* derived_member = base_member;
    Derived object;
    object.value = 4;
    assert(object.*derived_member == 4);
    return 0;
}
