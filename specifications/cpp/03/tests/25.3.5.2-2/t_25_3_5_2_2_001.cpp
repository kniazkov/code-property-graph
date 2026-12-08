#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 3};
    int b[2] = {2, 4};
    int c[4];
    std::set_union(a, a + 2, b, b + 2, c);
    assert(c[0] == 1);
    return 0;
}
