#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {3, 1, 2, 4};
    assert(std::min_element(a, a + 4) == a + 1);
    return 0;
}
