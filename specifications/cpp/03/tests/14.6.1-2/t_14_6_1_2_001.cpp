#include <cassert>

template <class T> class Y;
template <> class Y<int> { public: Y* p; };

int main() {
    Y<int> y;
    y.p = 0;
    assert(y.p == 0);
    return 0;
}
