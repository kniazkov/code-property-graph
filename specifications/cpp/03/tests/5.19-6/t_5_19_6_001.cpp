#include <cassert>

struct A { int m; };
int A::* pm = &A::m;

int main() {
    A a;
    a.*pm = 5;
    assert(a.m == 5);
    return 0;
}
