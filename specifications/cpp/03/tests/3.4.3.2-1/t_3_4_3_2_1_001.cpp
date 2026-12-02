#include <cassert>

namespace N { int value = 4; }

int main() {
    assert(N::value == 4);
    return 0;
}
