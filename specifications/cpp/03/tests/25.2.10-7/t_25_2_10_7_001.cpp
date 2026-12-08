#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[3];
    std::rotate_copy(a, a + 1, a + 3, b);
    assert(b[0] == 2);
    return 0;
}
