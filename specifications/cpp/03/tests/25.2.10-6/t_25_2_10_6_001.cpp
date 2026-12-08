#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[3];
    int* p = std::rotate_copy(a, a + 1, a + 3, b);
    assert(p == b + 3);
    return 0;
}
