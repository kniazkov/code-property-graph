#include <cassert>

struct A {
    A() throw() { }
    ~A() throw() { }
};
struct B {
    A a;
};

int main() {
    B b;
    assert(true);
    return 0;
}
