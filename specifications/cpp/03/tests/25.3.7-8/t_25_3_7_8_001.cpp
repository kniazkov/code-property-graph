#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {2, 1, 3};
    assert(std::min_element(a, a + 3) == a + 1);
    return 0;
}
