#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 3, 4};
    int b[2] = {2, 3};
    assert(std::includes(a, a + 4, b, b + 2));
    int c[1] = {5};
    assert(!std::includes(a, a + 4, c, c + 1));
    return 0;
}
