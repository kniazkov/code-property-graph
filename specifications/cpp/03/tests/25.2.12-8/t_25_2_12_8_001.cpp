#include <algorithm>
#include <cassert>

bool is_even(int x) { return x % 2 == 0; }

int main() {
    int a[4] = {1, 2, 3, 4};
    int* mid = std::stable_partition(a, a + 4, is_even);
    assert(mid - a == 2);
    return 0;
}
