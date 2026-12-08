#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {5, 1, 4, 2, 3};
    std::partial_sort(a, a + 3, a + 5);
    assert(a[0] == 1);
    assert(a[1] == 2);
    assert(a[2] == 3);
    return 0;
}
