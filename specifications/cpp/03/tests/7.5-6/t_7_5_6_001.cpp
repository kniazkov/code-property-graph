#include <cassert>

namespace A { extern "C" int f() { return 7; } }
namespace B { extern "C" int f(); }

int main() {
    assert(A::f() == 7);
    assert(B::f() == 7);
    return 0;
}
