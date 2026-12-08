#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 3, 5};
    int b[3] = {2, 4, 6};
    int c[6];
    std::merge(a, a + 3, b, b + 3, c);
    for (int i = 1; i < 6; ++i) {
        assert(!(c[i] < c[i - 1]));
    }
    return 0;
}
