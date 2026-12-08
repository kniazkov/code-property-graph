#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 2};
    int b[2] = {3, 4};
    std::swap_ranges(a, a + 2, b);
    assert(a[0] == 3);
    assert(b[0] == 1);
    return 0;
}
