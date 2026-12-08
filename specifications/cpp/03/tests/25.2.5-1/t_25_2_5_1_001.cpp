#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {0, 0, 0};
    std::fill(a, a + 3, 7);
    assert(a[0] == 7);
    assert(a[2] == 7);
    return 0;
}
