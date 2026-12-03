#include <cassert>

struct S {
    int a;
    int f() const { return a; }
};

int main() {
    S s;
    s.a = 3;
    assert(s.f() == 3);
    return 0;
}
