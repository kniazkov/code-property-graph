#include <cassert>

namespace A { int i = 1; }
using namespace A;
namespace A { int j = 2; }

int main() {
    assert(i + j == 3);
    return 0;
}
