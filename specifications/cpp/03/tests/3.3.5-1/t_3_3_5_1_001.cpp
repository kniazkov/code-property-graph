#include <cassert>

namespace N { int i = 1; }
namespace N { int g() { return i; } }

int main() {
    assert(N::g() == 1);
    return 0;
}
