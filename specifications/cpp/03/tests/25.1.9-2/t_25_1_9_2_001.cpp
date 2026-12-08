#include <algorithm>
#include <cassert>

int main() {
    int a[6] = {3, 1, 2, 1, 2, 4};
    int b[2] = {1, 2};
    assert(std::search(a, a + 6, b, b + 2) == a + 1);
    int c[1] = {9};
    assert(std::search(a, a + 6, c, c + 1) == a + 6);
    return 0;
}
