#include <cassert>
#include <numeric>

int main() {
    int a[2] = {3, 4};
    int r[2];
    std::partial_sum(a, a + 2, r);
    assert(r[0] == 3);
    assert(r[1] == 7);
    return 0;
}
