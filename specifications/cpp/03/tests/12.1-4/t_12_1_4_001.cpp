#include <cassert>

class C {
public:
    int v;
    C() : v(1) {}
};

int main() {
    const C c;
    assert(c.v == 1);
    return 0;
}
