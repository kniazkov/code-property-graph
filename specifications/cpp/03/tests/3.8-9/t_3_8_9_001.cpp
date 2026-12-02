#include <cassert>

struct B {
    int value;
    B() : value(1) { }
    ~B() { }
};

int main() {
    const B b;
    assert(b.value == 1);
    return 0;
}
