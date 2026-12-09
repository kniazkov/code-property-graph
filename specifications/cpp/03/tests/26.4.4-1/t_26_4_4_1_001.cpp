#include <cassert>
#include <numeric>

int main() {
    int a[3] = {1, 3, 6};
    int r[3];
    std::adjacent_difference(a, a + 3, r);
    assert(r[0] == 1);
    assert(r[1] == 2);
    assert(r[2] == 3);
    return 0;
}
