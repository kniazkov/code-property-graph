#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 2, 2, 3, 4};
    assert(std::lower_bound(a, a + 5, 2) == a + 1);
    assert(std::lower_bound(a, a + 5, 0) == a);
    assert(std::lower_bound(a, a + 5, 9) == a + 5);
    return 0;
}
