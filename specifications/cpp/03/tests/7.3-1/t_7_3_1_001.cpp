#include <cassert>

namespace N { int a = 1; }
namespace N { int b = 2; }

int main() {
    assert(N::a + N::b == 3);
    return 0;
}
