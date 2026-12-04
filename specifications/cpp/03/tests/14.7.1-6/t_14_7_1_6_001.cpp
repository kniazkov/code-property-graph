#include <cassert>

template <class T> class X { public: T v; };

int main() {
    X<int> ch;
    ch.v = 1;
    assert(ch.v == 1);
    return 0;
}
