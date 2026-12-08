#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {3, 1, 2};
    std::nth_element(a, a + 1, a + 3);
    assert(a[1] == 2);
    return 0;
}
