#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 2, 2, 3, 4};
    assert(std::upper_bound(a, a + 5, 2) == a + 3);
    assert(std::upper_bound(a, a + 5, 9) == a + 5);
    return 0;
}
