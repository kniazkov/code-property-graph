#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {2, 3, 1};
    std::stable_sort(a, a + 3);
    assert(a[0] == 1);
    return 0;
}
