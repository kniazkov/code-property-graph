#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 3, 4};
    std::make_heap(a, a + 4);
    std::pop_heap(a, a + 4);
    assert(a[3] == 4);
    return 0;
}
