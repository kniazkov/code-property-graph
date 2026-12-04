#include <cassert>

namespace N { template <class T1, class T2> struct A { int v; }; }
using N::A;
namespace N { template <class T> struct A<T, T*> { long v; }; }

int main() {
    A<int, int*> a;
    a.v = 1;
    assert(a.v == 1);
    return 0;
}
