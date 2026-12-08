#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 1, 2, 3, 3};
    int b[5];
    std::unique_copy(a, a + 5, b);
    assert(b[0] == 1);
    assert(b[1] == 2);
    assert(b[2] == 3);
    return 0;
}
