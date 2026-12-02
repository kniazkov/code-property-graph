#include <cassert>

namespace X {
    int f() { return 5; }
}

int main() {
    assert(X::f() == 5);
    return 0;
}
