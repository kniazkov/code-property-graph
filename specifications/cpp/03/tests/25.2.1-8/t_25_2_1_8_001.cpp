#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 2};
    int b[2];
    std::copy_backward(a, a + 2, b + 2);
    assert(b[0] == 1);
    assert(b[1] == 2);
    return 0;
}
