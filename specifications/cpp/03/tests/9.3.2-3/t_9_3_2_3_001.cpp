#include <cassert>

struct S {
    volatile int a;
    int f() volatile { return a; }
};

int main() {
    S s;
    s.a = 4;
    assert(s.f() == 4);
    return 0;
}
