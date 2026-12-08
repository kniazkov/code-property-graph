#include <algorithm>
#include <cassert>

int twice(int x) { return 2 * x; }

int main() {
    int a[3] = {1, 2, 3};
    int b[3];
    std::transform(a, a + 3, b, twice);
    assert(b[0] == 2);
    assert(b[1] == 4);
    assert(b[2] == 6);
    return 0;
}
