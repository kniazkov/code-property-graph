#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {3, 1, 2};
    std::sort(a, a + 3);
    assert(a[0] == 1);
    assert(a[2] == 3);
    return 0;
}
