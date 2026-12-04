#include <cassert>

template <class T> T max(T a, T b) { return a > b ? a : b; }

int main() {
    int a = 1, b = 2;
    assert(max(a, b) == 2);
    return 0;
}
