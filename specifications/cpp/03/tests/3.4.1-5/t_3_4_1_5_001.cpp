#include <cassert>

namespace A { int first = 1; }
namespace A { int second = first + 1; }

int main() {
    assert(A::second == 2);
    return 0;
}
