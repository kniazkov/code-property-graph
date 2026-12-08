#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {5, 1, 4, 2, 3};
    int b[3];
    std::partial_sort_copy(a, a + 5, b, b + 3);
    assert(b[0] == 1);
    assert(b[1] == 2);
    assert(b[2] == 3);
    return 0;
}
