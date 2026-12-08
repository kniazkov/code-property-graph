#include <algorithm>
#include <cassert>

bool is_even(int x) { return x % 2 == 0; }

int main() {
    int a[4] = {1, 2, 3, 4};
    int* mid = std::stable_partition(a, a + 4, is_even);
    assert(mid - a == 2);
    assert(a[0] == 2);
    assert(a[1] == 4);
    assert(a[2] == 1);
    assert(a[3] == 3);
    return 0;
}
