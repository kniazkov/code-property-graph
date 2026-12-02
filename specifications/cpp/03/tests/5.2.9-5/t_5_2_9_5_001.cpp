#include <cassert>

struct Base {};
struct Derived : Base {};

int main() {
    Derived object;
    Base& base = object;
    Derived& derived = static_cast<Derived&>(base);
    assert(&derived == &object);
    return 0;
}
