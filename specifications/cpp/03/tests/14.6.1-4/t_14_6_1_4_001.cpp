#include <cassert>

template <class T, int i> class Y { public: T v; };

int main() {
    Y<int, 2> y;
    y.v = 1;
    assert(y.v == 1);
    return 0;
}
