#include <cassert>

class C {
public:
    int v;
    C();
};
C::C() : v(2) {}

int main() {
    C c;
    assert(c.v == 2);
    return 0;
}
