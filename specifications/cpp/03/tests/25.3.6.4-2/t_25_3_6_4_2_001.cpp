#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {2, 3, 1};
    std::make_heap(a, a + 3);
    std::sort_heap(a, a + 3);
    assert(a[0] == 1);
    return 0;
}
