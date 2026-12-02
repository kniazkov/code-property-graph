#include <cassert>

struct Base {
    int value;
};

struct Derived : Base {};

int main() {
    Derived object;
    object.value = 1;
    assert(object.value == 1);
    return 0;
}
