#include <cassert>

struct S1 { int a; int b; };
struct S2 { int a; int b; int c; };
union U { S1 s1; S2 s2; };

int main() {
    U u;
    u.s1.a = 1;
    u.s1.b = 2;
    assert(u.s2.a == 1);
    assert(u.s2.b == 2);
    return 0;
}
