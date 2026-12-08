#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 1};
    int b[2] = {0, 0};
    std::remove_copy(a, a + 2, b, 1);
    assert(b[0] == 0);
    assert(b[1] == 0);
    return 0;
}
