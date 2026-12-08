#include <algorithm>
#include <cassert>

int main() {
    int a[6] = {1, 2, 1, 2, 3, 1};
    int b[2] = {1, 2};
    assert(std::find_end(a, a + 6, b, b + 2) == a + 2);
    int c[1] = {9};
    assert(std::find_end(a, a + 6, c, c + 1) == a + 6);
    return 0;
}
