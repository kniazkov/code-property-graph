#include <cassert>

struct S;

struct S { int v; };

int main() {
    S s;
    s.v = 2;
    assert(s.v == 2);
    return 0;
}
