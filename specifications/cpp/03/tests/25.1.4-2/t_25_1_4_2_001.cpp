#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {5, 6, 7, 8};
    int b[2] = {9, 5};
    assert(std::find_first_of(a, a + 4, b, b + 2) == a);
    int c[1] = {1};
    assert(std::find_first_of(a, a + 4, c, c + 1) == a + 4);
    return 0;
}
