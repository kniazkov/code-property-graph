#include <cassert>

struct A {
    int v;
    A(int x) : v(x) {}
};

int main() {
    A a = 5;
    assert(a.v == 5);
    return 0;
}
