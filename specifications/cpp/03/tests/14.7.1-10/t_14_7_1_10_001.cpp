#include <cassert>

namespace N { template <class T> class List { public: T* get() { return 0; } }; }

int main() {
    N::List<int> l;
    assert(l.get() == 0);
    return 0;
}
