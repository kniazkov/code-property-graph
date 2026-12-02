#include <cassert>

struct Base {
    int value;
};

struct Derived : Base {
    int value;
};

int main() {
    Derived d;
    d.Base::value = 1;
    d.value = 2;
    assert(d.Base::value == 1);
    assert(d.value == 2);
    return 0;
}
