#include <cassert>

struct S { int f() const { return 1; } };

int main() {
    const S s;
    assert(s.f() == 1);
    return 0;
}
