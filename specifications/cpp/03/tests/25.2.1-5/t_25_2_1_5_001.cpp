#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[3] = {0, 0, 0};
    std::copy_backward(a, a + 3, b + 3);
    assert(b[0] == 1);
    assert(b[1] == 2);
    assert(b[2] == 3);
    return 0;
}
