#include <cassert>

namespace A { int g() { return 3; } }
namespace X { using A::g; }

int main() {
    assert(X::g() == 3);
    return 0;
}
