#include <cassert>

template <class T> class X;
template <> class X<int>;

int main() {
    X<int>* p = 0;
    assert(p == 0);
    return 0;
}
