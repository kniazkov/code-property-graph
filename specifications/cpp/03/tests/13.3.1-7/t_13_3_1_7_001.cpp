#include <cassert>

template <typename T> T twice(T x) { return x + x; }
int twice(int x) { return x * 2; }

int main() {
    assert(twice(3) == 6);
    assert(twice(1.5) == 3.0);
    return 0;
}
