#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {4, 3, 2, 1};
    int b[2];
    std::partial_sort_copy(a, a + 4, b, b + 2);
    assert(b[0] == 1);
    assert(b[1] == 2);
    return 0;
}
