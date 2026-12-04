#include <cassert>

namespace N { template <class T> class Y { public: void mf() { } }; }
template class N::Y<char*>;

int main() {
    N::Y<char*> y;
    y.mf();
    assert(true);
    return 0;
}
