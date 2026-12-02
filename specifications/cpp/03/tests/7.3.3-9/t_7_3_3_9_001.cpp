#include <cassert>

namespace A { int f(int) { return 1; } }
using A::f;
namespace A { int f(char) { return 2; } }

int main() {
    assert(f('a') == 1);
    return 0;
}
