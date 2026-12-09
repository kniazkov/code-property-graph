#include <cassert>
#include <numeric>

int main() {
    int a[3] = {1, 2, 4};
    int r[3];
    int* end = std::adjacent_difference(a, a + 3, r);
    assert(end == r + 3);
    return 0;
}
