#include <cassert>

namespace A {
    struct x { };
    int x;
}

namespace C {
    using namespace A;
    int i = C::x;
}

int main() {
    assert(C::i == 0);
    return 0;
}
