#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {3, 1, 2, 4};
    assert(std::max_element(a, a + 4) == a + 3);
    return 0;
}
