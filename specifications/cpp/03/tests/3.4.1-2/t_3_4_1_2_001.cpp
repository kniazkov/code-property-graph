#include <cassert>

namespace A { int value = 5; }
namespace B { using namespace A; int get() { return value; } }

int main() {
    assert(B::get() == 5);
    return 0;
}
