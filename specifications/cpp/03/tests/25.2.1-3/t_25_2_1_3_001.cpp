#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[3];
    std::copy(a, a + 3, b);
    assert(b[0] == 1);
    return 0;
}
