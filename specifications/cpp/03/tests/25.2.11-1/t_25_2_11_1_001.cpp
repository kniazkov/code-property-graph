#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 2, 3, 4, 5};
    int b[5] = {1, 2, 3, 4, 5};
    std::random_shuffle(a, a + 5);
    std::sort(a, a + 5);
    for (int i = 0; i < 5; ++i) {
        assert(a[i] == b[i]);
    }
    return 0;
}
