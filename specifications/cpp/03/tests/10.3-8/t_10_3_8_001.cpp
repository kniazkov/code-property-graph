#include <cassert>

struct Base {
    virtual int value() { return 1; }
    virtual int other() = 0;
};

struct Derived : Base {
    int other() { return 2; }
};

int main() {
    Derived d;
    assert(d.value() == 1);
    assert(d.other() == 2);
    return 0;
}
