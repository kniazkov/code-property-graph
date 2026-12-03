#include <cassert>

template <typename T> T id(T x) { return x; }

int main() {
    int (*p)(int) = &id<int>;
    assert(p(3) == 3);
    return 0;
}
