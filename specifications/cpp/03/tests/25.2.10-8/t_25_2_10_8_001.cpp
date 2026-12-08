#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 2};
    int b[2];
    std::rotate_copy(a, a + 1, a + 2, b);
    assert(b[0] == 2);
    assert(b[1] == 1);
    return 0;
}
