#include <cassert>

namespace A { namespace B { int v = 2; } }

int main() {
    assert(A::B::v == 2);
    return 0;
}
