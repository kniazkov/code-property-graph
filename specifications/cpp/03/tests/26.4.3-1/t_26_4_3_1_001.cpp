#include <cassert>
#include <numeric>

int main() {
    int a[3] = {1, 2, 3};
    int r[3];
    std::partial_sum(a, a + 3, r);
    assert(r[0] == 1);
    assert(r[1] == 3);
    assert(r[2] == 6);
    return 0;
}
