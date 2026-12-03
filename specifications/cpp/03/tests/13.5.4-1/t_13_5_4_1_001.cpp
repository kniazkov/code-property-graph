#include <cassert>

struct A {
    int operator()(int x, int y = 2) const { return x + y; }
};

int main() {
    A a;
    assert(a(3) == 5);
    assert(a(3, 4) == 7);
    return 0;
}
