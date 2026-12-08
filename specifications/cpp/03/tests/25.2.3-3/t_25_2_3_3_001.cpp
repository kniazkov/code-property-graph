#include <algorithm>
#include <cassert>

int twice(int x) { return 2 * x; }

int main() {
    int a[3] = {1, 2, 3};
    int b[3];
    int* p = std::transform(a, a + 3, b, twice);
    assert(p == b + 3);
    return 0;
}
