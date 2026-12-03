#include <cassert>

struct S { int a; };

int main() {
    S s;
    s.a = 1;
    assert(s.a == 1);
    return 0;
}
