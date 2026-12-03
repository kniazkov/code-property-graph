#include <cassert>

struct X {
    int f() { return sizeof(X); }
};

int main() {
    X x;
    assert(x.f() == sizeof(X));
    return 0;
}
