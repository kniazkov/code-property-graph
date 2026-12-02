#include <cassert>

namespace Y { int value = 1; }
namespace A { using namespace Y; }

int main() {
    assert(A::value == 1);
    return 0;
}
