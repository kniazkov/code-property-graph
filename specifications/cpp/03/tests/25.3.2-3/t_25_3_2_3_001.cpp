#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {4, 3, 2, 1};
    std::nth_element(a, a + 1, a + 4);
    assert(a[1] == 2);
    return 0;
}
