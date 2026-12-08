#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[3];
    int* p = std::copy_backward(a, a + 3, b + 3);
    assert(p == b);
    return 0;
}
