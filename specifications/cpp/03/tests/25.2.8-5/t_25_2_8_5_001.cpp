#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 1, 2, 2};
    int b[4];
    std::unique_copy(a, a + 4, b);
    assert(b[0] == 1);
    assert(b[1] == 2);
    return 0;
}
