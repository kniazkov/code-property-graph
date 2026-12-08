#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {4, 3, 2, 1};
    std::partial_sort(a, a + 2, a + 4);
    assert(a[0] == 1);
    assert(a[1] == 2);
    return 0;
}
