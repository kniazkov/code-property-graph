#include <cassert>

namespace N { int v = 1; }

int main() {
    assert(N::v == 1);
    return 0;
}
