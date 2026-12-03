#include <cassert>

struct S { int f() const { return 1; } };

int main() {
    S s;
    const S cs = s;
    assert(cs.f() == 1);
    assert(s.f() == 1);
    return 0;
}
