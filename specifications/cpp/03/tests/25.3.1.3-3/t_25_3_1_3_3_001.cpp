#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {5, 4, 3, 2, 1};
    std::partial_sort(a, a + 3, a + 5);
    assert(a[2] == 3);
    return 0;
}
