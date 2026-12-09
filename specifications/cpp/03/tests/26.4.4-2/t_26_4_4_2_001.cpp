#include <cassert>
#include <functional>
#include <numeric>

int main() {
    int a[3] = {2, 5, 9};
    int r[3];
    std::adjacent_difference(a, a + 3, r, std::plus<int>());
    assert(r[0] == 2);
    assert(r[1] == 7);
    assert(r[2] == 14);
    return 0;
}
