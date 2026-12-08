#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 1, 1, 2, 2};
    int* end = std::unique(a, a + 5);
    assert(end == a + 2);
    return 0;
}
