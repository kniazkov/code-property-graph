#include <cassert>

namespace VeryLongName { int v = 2; }
namespace Short = VeryLongName;

int main() {
    assert(Short::v == 2);
    return 0;
}
