#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {4, 5};
    int b[2];
    std::copy(a, a + 2, b);
    assert(b[0] == 4);
    assert(b[1] == 5);
    return 0;
}
