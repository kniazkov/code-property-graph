#include <cassert>

namespace N { int value = 3; }
namespace M { using namespace N; }

int main() {
    assert(N::value == 3);
    assert(M::value == 3);
    return 0;
}
