#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[3];
    int* end = std::copy(a, a + 3, b);
    assert(end == b + 3);
    return 0;
}
