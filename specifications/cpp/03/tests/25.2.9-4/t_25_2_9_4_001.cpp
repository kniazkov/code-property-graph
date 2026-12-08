#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[3];
    std::reverse_copy(a, a + 3, b);
    assert(b[0] == 3);
    assert(b[1] == 2);
    assert(b[2] == 1);
    return 0;
}
