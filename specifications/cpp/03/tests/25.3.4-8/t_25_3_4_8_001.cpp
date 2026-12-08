#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 3, 4};
    std::inplace_merge(a, a + 2, a + 4);
    assert(a[0] == 1);
    assert(a[3] == 4);
    return 0;
}
