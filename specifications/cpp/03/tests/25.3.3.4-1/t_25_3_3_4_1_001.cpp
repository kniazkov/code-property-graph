#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 2, 2, 3, 4};
    assert(std::binary_search(a, a + 5, 2));
    return 0;
}
