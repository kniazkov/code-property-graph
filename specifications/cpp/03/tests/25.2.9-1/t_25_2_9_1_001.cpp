#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 3, 4};
    std::reverse(a, a + 4);
    assert(a[0] == 4);
    assert(a[1] == 3);
    assert(a[2] == 2);
    assert(a[3] == 1);
    return 0;
}
