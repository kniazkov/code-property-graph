#include <cassert>

namespace Long { int value = 1; }
namespace Short = Long;

int main() {
    assert(Short::value == 1);
    return 0;
}
