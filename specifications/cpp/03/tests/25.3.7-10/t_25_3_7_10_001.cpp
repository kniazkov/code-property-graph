#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {2, 3, 1};
    assert(std::max_element(a, a + 3) == a + 1);
    return 0;
}
