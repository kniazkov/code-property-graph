#include <algorithm>
#include <cassert>

bool is_even(int x) { return x % 2 == 0; }

int main() {
    int a[6] = {1, 2, 3, 4, 5, 6};
    std::stable_partition(a, a + 6, is_even);
    assert(a[0] == 2);
    assert(a[1] == 4);
    assert(a[2] == 6);
    assert(a[3] == 1);
    assert(a[4] == 3);
    assert(a[5] == 5);
    return 0;
}
