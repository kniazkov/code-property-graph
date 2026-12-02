#include <cassert>

int constructed = 0;

struct A {
    A() { constructed++; }
};

void make() {
    static A a;
}

int main() {
    make();
    make();
    assert(constructed == 1);
    return 0;
}
