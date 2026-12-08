#include <algorithm>
#include <cassert>

int twice(int x) { return 2 * x; }

int main() {
    int a[2] = {1, 2};
    int b[2];
    std::transform(a, a + 2, b, twice);
    assert(b[0] == 2);
    assert(b[1] == 4);
    return 0;
}
