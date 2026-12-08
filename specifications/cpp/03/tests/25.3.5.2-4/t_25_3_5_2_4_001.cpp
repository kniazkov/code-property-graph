#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 2};
    int b[2] = {3, 4};
    int c[4];
    std::set_union(a, a + 2, b, b + 2, c);
    assert(c[0] == 1);
    assert(c[3] == 4);
    return 0;
}
