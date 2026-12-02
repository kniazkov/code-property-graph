#include <cassert>

struct Base {
    virtual ~Base() {}
};

struct Derived : Base {};

int main() {
    Derived object;
    Base* base = &object;
    void* erased = dynamic_cast<void*>(base);
    assert(erased == static_cast<void*>(&object));
    return 0;
}
