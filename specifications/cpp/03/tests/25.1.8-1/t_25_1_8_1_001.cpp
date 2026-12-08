#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[3] = {1, 2, 3};
    int c[3] = {1, 2, 4};
    assert(std::equal(a, a + 3, b));
    assert(!std::equal(a, a + 3, c));
    return 0;
}
