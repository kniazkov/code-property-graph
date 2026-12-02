#include <cassert>

namespace Q {
    namespace V {
        int f();
    }
    int V::f() { return 1; }
}

int main() {
    assert(Q::V::f() == 1);
    return 0;
}
