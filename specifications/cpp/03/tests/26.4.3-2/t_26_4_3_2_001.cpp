#include <cassert>
#include <numeric>

int main() {
    int a[3] = {1, 2, 3};
    int r[3];
    int* end = std::partial_sum(a, a + 3, r);
    assert(end == r + 3);
    return 0;
}
