#include <cassert>

namespace N { int v = 3; }

int main() {
    assert(N::v == 3);
    return 0;
}
