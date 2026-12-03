#include <cassert>

class C {
public:
    int v;
    C(int x) : v(x) {}
};

int main() {
    C c = C(3);
    assert(c.v == 3);
    return 0;
}
