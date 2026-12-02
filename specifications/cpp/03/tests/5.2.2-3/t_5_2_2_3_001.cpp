#include <cassert>

struct Base {
    virtual int value() { return 1; }
};

struct Derived : Base {
    int value() { return 2; }
};

int main() {
    Derived object;
    Base& reference = object;
    assert(reference.value() == 2);
    return 0;
}
