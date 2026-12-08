#include <algorithm>
#include <cassert>

bool is_even(int x) { return x % 2 == 0; }

int main() {
    int a[4] = {1, 2, 3, 4};
    int* mid = std::partition(a, a + 4, is_even);
    for (int* p = a; p != mid; ++p) {
        assert(is_even(*p));
    }
    for (int* p = mid; p != a + 4; ++p) {
        assert(!is_even(*p));
    }
    return 0;
}
