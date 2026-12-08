#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 3, 4};
    assert(std::upper_bound(a, a + 4, 2) == a + 2);
    return 0;
}
