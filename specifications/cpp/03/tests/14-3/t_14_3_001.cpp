#include <cassert>

template <typename T> T id(T x) { return x; }

int main() {
    assert(id(4) == 4);
    return 0;
}
