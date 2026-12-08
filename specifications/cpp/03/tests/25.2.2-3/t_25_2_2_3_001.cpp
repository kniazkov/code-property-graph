#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[3] = {4, 5, 6};
    std::swap_ranges(a, a + 3, b);
    assert(a[0] == 4);
    assert(b[0] == 1);
    assert(a[2] == 6);
    assert(b[2] == 3);
    return 0;
}
