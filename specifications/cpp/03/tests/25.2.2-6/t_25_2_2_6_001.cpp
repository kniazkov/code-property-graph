#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 2};
    int b[2] = {3, 4};
    std::swap_ranges(a, a + 2, b);
    assert(a[1] == 4);
    assert(b[1] == 2);
    return 0;
}
