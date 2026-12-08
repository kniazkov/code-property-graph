#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    std::fill(a, a + 3, 9);
    assert(a[0] == 9);
    assert(a[1] == 9);
    assert(a[2] == 9);
    return 0;
}
