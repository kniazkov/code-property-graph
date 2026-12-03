#include <cassert>

template <typename T> T twice(T x) { return x + x; }

int main() {
    assert(twice(3) == 6);
    return 0;
}
