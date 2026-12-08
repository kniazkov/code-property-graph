#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {5, 1, 4, 2, 3};
    std::nth_element(a, a + 2, a + 5);
    assert(a[2] == 3);
    for (int i = 0; i < 2; ++i) {
        assert(!(a[2] < a[i]));
    }
    for (int i = 3; i < 5; ++i) {
        assert(!(a[i] < a[2]));
    }
    return 0;
}
