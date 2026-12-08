#include <algorithm>
#include <cassert>

int main() {
    int a[6] = {1, 1, 2, 2, 2, 3};
    int* end = std::unique(a, a + 6);
    assert(end == a + 3);
    assert(a[0] == 1);
    assert(a[1] == 2);
    assert(a[2] == 3);
    return 0;
}
