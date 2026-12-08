#include <algorithm>
#include <cassert>
#include <functional>

int main() {
    int a[3] = {1, 2, 3};
    int b[3];
    std::transform(a, a + 3, b, std::negate<int>());
    assert(b[0] == -1);
    return 0;
}
