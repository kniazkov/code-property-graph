#include <cassert>

template <typename T> T id(T x) { return x; }

int main() {
    assert(id(1) == 1);
    return 0;
}
