#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 1, 2};
    std::unique(a, a + 3);
    assert(a[0] == 1);
    assert(a[1] == 2);
    return 0;
}
