#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {2, 1, 2, 1};
    std::sort(a, a + 4);
    assert(a[0] == 1);
    assert(a[1] == 1);
    assert(a[2] == 2);
    assert(a[3] == 2);
    return 0;
}
