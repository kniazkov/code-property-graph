#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {4, 5, 4};
    int b[3];
    std::replace_copy(a, a + 3, b, 4, 0);
    assert(b[0] == 0);
    assert(b[1] == 5);
    assert(b[2] == 0);
    return 0;
}
