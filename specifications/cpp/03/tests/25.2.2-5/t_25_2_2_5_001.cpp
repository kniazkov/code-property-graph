#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 2};
    int b[2] = {3, 4};
    int* p = std::swap_ranges(a, a + 2, b);
    assert(p == b + 2);
    return 0;
}
