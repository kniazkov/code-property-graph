#include <cassert>

template <class T> T id(T x) { return x; }

int main() {
    assert(id(1) == 1);
    assert(id('a') == 'a');
    return 0;
}
