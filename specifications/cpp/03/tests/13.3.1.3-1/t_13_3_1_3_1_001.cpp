#include <cassert>

struct A {
    int v;
    A(int x) : v(x) {}
};

int main() {
    A a(3);
    assert(a.v == 3);
    return 0;
}
