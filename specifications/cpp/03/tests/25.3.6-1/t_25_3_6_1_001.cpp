#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {3, 1, 4, 1, 5};
    std::make_heap(a, a + 5);
    assert(a[0] >= a[1]);
    assert(a[0] >= a[2]);
    return 0;
}
