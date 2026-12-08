#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 1};
    int b[2];
    std::replace_copy(a, a + 2, b, 1, 2);
    assert(b[0] == 2);
    assert(b[1] == 2);
    return 0;
}
