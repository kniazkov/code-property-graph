#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {4, 2, 3, 1};
    std::make_heap(a, a + 4);
    std::pop_heap(a, a + 4);
    assert(a[3] == 4);
    return 0;
}
