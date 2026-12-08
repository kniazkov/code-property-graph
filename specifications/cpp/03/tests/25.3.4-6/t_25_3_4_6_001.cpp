#include <algorithm>
#include <cassert>

int main() {
    int a[6] = {1, 3, 5, 2, 4, 6};
    std::inplace_merge(a, a + 3, a + 6);
    for (int i = 1; i < 6; ++i) {
        assert(!(a[i] < a[i - 1]));
    }
    return 0;
}
