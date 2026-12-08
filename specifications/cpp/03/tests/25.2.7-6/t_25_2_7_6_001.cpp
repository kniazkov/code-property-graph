#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 1, 3};
    int b[4];
    std::remove_copy(a, a + 4, b, 1);
    assert(b[0] == 2);
    assert(b[1] == 3);
    return 0;
}
