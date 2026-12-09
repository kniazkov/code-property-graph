#include <cassert>
#include <numeric>

int main() {
    int a[2] = {1, 2};
    int r[2];
    std::partial_sum(a, a + 2, r);
    assert(r[1] == 3);
    return 0;
}
