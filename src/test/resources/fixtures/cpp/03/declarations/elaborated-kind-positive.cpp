#include <cassert>

class C { public: int v; };

int main() {
    class C c;
    c.v = 1;
    assert(c.v == 1);
    return 0;
}
