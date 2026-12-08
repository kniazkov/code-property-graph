#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {3, 1, 2};
    std::make_heap(a, a + 3);
    std::pop_heap(a, a + 3);
    assert(a[2] == 3);
    return 0;
}
