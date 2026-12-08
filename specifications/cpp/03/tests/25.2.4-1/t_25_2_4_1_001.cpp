#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 1};
    std::replace(a, a + 3, 1, 9);
    assert(a[0] == 9);
    assert(a[1] == 2);
    assert(a[2] == 9);
    return 0;
}
