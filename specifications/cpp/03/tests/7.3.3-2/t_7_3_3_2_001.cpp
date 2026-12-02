#include <cassert>

namespace N { enum E { e1, e2 }; }
using N::E;

int main() {
    E e = N::e1;
    assert(e == N::e1);
    return 0;
}
