#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 2, 3, 4, 5};
    std::rotate(a, a + 2, a + 5);
    assert(a[0] == 3);
    assert(a[1] == 4);
    assert(a[2] == 5);
    assert(a[3] == 1);
    assert(a[4] == 2);
    return 0;
}
