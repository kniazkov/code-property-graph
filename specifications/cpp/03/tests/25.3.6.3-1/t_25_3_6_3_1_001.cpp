#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 3, 2, 4};
    std::make_heap(a, a + 4);
    assert(a[0] == 4);
    return 0;
}
