#include <cassert>
#include <typeinfo>

struct Base {
    virtual ~Base() {}
};

struct Derived : Base {};

int main() {
    int value = 0;
    Base* object = new Derived;
    assert(&value != 0);
    assert(typeid(*object) == typeid(Derived));
    delete object;
    return 0;
}
