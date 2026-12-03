#include <cassert>

class C {
public:
    int f(int i = 3) { return i; }
};

int main() {
    C c;
    assert(c.f() == 3);
    return 0;
}
