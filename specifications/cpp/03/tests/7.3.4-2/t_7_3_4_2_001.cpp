#include <cassert>

namespace M { int i = 2; }
namespace N { using namespace M; }
using namespace N;

int main() {
    assert(i == 2);
    return 0;
}
