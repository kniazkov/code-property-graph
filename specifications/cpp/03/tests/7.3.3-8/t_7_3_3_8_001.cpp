#include <cassert>

namespace A { int i = 2; }
namespace A1 {
    using A::i;
    using A::i;
}

int main() {
    assert(A1::i == 2);
    return 0;
}
