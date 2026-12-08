#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 1, 2, 3, 3};
    int b[5];
    int* end = std::unique_copy(a, a + 5, b);
    assert(end == b + 3);
    return 0;
}
