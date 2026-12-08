#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {7, 8, 9};
    int b[3];
    std::copy_backward(a, a + 3, b + 3);
    assert(b[0] == 7);
    return 0;
}
