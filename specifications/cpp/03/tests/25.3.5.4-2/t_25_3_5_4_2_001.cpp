#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 2};
    int b[1] = {2};
    int c[2];
    std::set_difference(a, a + 2, b, b + 1, c);
    assert(c[0] == 1);
    return 0;
}
