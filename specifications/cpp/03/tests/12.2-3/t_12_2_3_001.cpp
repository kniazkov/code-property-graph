#include <cassert>

int alive = 0;
struct A {
    A() { ++alive; }
    ~A() { --alive; }
};

int main() {
    assert(alive == 0);
    { A a; assert(alive == 1); }
    assert(alive == 0);
    return 0;
}
