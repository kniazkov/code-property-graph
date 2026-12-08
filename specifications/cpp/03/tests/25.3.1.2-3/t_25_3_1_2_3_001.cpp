#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {4, 3, 2, 1};
    std::stable_sort(a, a + 4);
    assert(a[0] == 1);
    assert(a[3] == 4);
    return 0;
}
