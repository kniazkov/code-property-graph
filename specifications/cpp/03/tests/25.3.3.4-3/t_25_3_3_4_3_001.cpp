#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 3, 4};
    assert(std::binary_search(a, a + 4, 3));
    return 0;
}
