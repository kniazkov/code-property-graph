#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 1, 3};
    int b[4];
    int* end = std::remove_copy(a, a + 4, b, 1);
    assert(end == b + 2);
    return 0;
}
