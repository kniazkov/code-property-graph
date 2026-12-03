#include <cassert>

template <typename T> T id(T x) { return x; }

int main() {
    assert(id(5) == 5);
    return 0;
}
