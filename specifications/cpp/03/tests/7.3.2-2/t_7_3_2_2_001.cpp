#include <cassert>

namespace N { int v = 3; }
namespace M = N;

int main() {
    assert(M::v == 3);
    return 0;
}
