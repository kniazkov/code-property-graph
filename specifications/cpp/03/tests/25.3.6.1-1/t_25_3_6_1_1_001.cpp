#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {3, 1, 2, 5};
    std::make_heap(a, a + 3);
    std::push_heap(a, a + 4);
    assert(a[0] == 5);
    return 0;
}
