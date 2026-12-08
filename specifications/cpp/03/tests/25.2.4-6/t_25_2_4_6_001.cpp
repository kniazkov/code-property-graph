#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[3];
    int* p = std::replace_copy(a, a + 3, b, 2, 0);
    assert(p == b + 3);
    return 0;
}
