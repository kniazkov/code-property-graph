#include <cassert>

struct S { int a; int b; };
union U { int a; char b; };

int main() {
    S s = { 1, 2 };
    U u;
    u.a = 3;
    assert(s.a == 1);
    assert(u.a == 3);
    return 0;
}
