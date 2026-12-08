#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {4, 3, 2, 1};
    std::make_heap(a, a + 4);
    std::sort_heap(a, a + 4);
    assert(a[0] == 1);
    assert(a[3] == 4);
    return 0;
}
