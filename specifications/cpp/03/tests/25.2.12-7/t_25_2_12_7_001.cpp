#include <algorithm>
#include <cassert>

bool is_even(int x) { return x % 2 == 0; }

int main() {
    int a[3] = {1, 2, 3};
    std::stable_partition(a, a + 3, is_even);
    assert(is_even(a[0]));
    return 0;
}
