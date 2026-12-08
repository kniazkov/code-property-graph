#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 2, 3, 4, 5};
    int b[5];
    std::rotate_copy(a, a + 2, a + 5, b);
    assert(b[0] == 3);
    assert(b[1] == 4);
    assert(b[2] == 5);
    assert(b[3] == 1);
    assert(b[4] == 2);
    return 0;
}
