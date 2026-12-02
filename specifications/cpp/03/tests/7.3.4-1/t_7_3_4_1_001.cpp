#include <cassert>

namespace A { int i = 1; }
using namespace A;

int main() {
    assert(i == 1);
    return 0;
}
