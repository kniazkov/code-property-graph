#include <cassert>

struct S { int v; };
typedef S T;

int main() {
    T t;
    t.v = 4;
    assert(t.v == 4);
    return 0;
}
