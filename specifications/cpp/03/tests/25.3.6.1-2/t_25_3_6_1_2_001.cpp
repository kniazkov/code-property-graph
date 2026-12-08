#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {2, 1, 3};
    std::make_heap(a, a + 2);
    std::push_heap(a, a + 3);
    assert(a[0] == 3);
    return 0;
}
