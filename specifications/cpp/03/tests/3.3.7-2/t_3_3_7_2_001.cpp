#include <cassert>

struct Tag { int v; };
int Tag = 3;

int main() {
    assert(Tag == 3);
    return 0;
}
