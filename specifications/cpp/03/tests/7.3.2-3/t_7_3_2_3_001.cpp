#include <cassert>

namespace N { int v = 1; }
namespace A = N;
namespace A = N;
namespace A = A;

int main() {
    assert(A::v == 1);
    return 0;
}
