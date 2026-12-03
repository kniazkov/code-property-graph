#include <cassert>

struct A { inline int f(); };
inline int A::f() { return 4; }

int main() {
    A a;
    assert(a.f() == 4);
    return 0;
}
