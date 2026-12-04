#include <cassert>

template <typename T> T id(T x) { return x; }

int main() {
    assert(id(3) == 3);
    return 0;
}
