#include <cassert>

namespace B { int b = 1; }
namespace A { using namespace B; int a = 2; }
namespace B { using namespace A; }

int main() {
    assert(A::a == 2);
    assert(B::a == 2);
    assert(A::b == 1);
    assert(B::b == 1);
    return 0;
}
