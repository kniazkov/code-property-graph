#include <cassert>

namespace N { int v = 4; }
using N::v;

int main() {
    assert(v == 4);
    return 0;
}
