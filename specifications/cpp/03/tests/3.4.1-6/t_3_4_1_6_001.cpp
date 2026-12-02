#include <cassert>

namespace A {
    int offset = 2;
    namespace N {
        int f() { return offset; }
    }
}

int main() {
    assert(A::N::f() == 2);
    return 0;
}
