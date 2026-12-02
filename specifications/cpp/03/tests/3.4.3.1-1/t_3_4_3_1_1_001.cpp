#include <cassert>

struct Base {
    int value;
};

struct Derived : Base {
};

int main() {
    Derived d;
    d.Base::value = 3;
    assert(d.Base::value == 3);
    return 0;
}
