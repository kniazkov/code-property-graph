#include <cassert>

struct A {
    int v;
    A() {}
    ~A() {}
};

int main() {
    A a;
    a.v = 1;
    assert(a.v == 1);
    return 0;
}
