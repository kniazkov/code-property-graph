#include <cassert>

template <class T> T id(T x) { return x; }

int main() {
    assert(id(3) == 3);
    return 0;
}
