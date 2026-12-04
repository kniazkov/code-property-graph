#include <cassert>

namespace { template <typename T> T id(T x) { return x; } }

int main() {
    assert(id(2) == 2);
    return 0;
}
