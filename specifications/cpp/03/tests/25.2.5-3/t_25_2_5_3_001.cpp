#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {0, 0};
    std::fill(a, a + 2, 1);
    assert(a[0] == 1);
    assert(a[1] == 1);
    return 0;
}
