#include <cassert>

namespace A { int a = 1; }
namespace B { using namespace A; }
namespace C { using namespace A; }
namespace BC { using namespace B; using namespace C; }

int main() {
    assert(BC::a == 1);
    return 0;
}
