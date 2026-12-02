#include <cassert>

struct A {
    int f() { return 2; }
};

int main() {
    A a;
    assert(a.f() == 2);
    return 0;
}
