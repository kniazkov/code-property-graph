#include <cassert>

struct X {
    int f() { return this != 0; }
};

int main() {
    X x;
    assert(x.f() == 1);
    return 0;
}
