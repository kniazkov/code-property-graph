#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    std::reverse(a, a + 3);
    assert(a[0] == 3);
    assert(a[2] == 1);
    return 0;
}
