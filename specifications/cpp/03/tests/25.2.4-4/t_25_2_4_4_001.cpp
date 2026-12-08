#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 1};
    int b[3];
    std::replace_copy(a, a + 3, b, 1, 7);
    assert(b[0] == 7);
    assert(b[1] == 2);
    assert(b[2] == 7);
    return 0;
}
