#include <cassert>

struct S;
extern S* sp;

struct S { int v; };
S global;
S* sp = &global;

int main() {
    global.v = 3;
    assert(sp->v == 3);
    return 0;
}
