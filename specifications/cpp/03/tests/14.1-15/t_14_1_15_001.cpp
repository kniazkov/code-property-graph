#include <cassert>

template <int i = (3 > 4)> class Y { public: int v; };

int main() {
    Y<> y;
    y.v = 1;
    assert(y.v == 1);
    return 0;
}
