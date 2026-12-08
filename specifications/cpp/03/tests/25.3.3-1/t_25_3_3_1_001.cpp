#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 2, 3, 4, 5};
    assert(std::binary_search(a, a + 5, 3));
    assert(!std::binary_search(a, a + 5, 6));
    return 0;
}
