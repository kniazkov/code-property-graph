#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {5, 4, 3, 2, 1};
    std::sort(a, a + 5);
    assert(a[0] == 1);
    assert(a[4] == 5);
    return 0;
}
