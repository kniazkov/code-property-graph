#include <cassert>

namespace A { int x = 1; }
namespace B { using namespace A; int x = 2; }

int main() {
    assert(B::x == 2);
    assert(A::x == 1);
    return 0;
}
