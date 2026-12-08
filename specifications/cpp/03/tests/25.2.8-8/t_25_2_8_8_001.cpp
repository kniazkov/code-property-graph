#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 1, 2};
    int b[3];
    std::unique_copy(a, a + 3, b);
    assert(b[0] == 1);
    assert(b[1] == 2);
    return 0;
}
