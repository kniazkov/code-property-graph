#include <cassert>

struct A {
    int v;
    int get() { return v; }
};

int main() {
    A a;
    a.v = 5;
    assert(a.get() == 5);
    return 0;
}
