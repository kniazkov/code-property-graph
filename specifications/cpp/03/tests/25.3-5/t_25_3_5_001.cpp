#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {3, 1, 2, 2};
    std::sort(a, a + 4);
    for (int i = 1; i < 4; ++i) {
        assert(!(a[i] < a[i - 1]));
    }
    return 0;
}
