#include <cassert>

struct Tag { int v; };
int Tag = 3;

int main() {
    struct Tag t;
    t.v = 4;
    assert(Tag == 3);
    assert(t.v == 4);
    return 0;
}
