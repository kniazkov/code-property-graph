#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 3, 4};
    std::rotate(a, a + 1, a + 4);
    assert(a[0] == 2);
    assert(a[3] == 1);
    return 0;
}
