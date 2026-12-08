#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 1};
    std::replace(a, a + 3, 1, 5);
    assert(a[0] == 5);
    assert(a[2] == 5);
    return 0;
}
