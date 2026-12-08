#include <algorithm>
#include <cassert>
#include <utility>

int main() {
    int a[2] = {1, 2};
    int b[2] = {1, 2};
    std::pair<int*, int*> p = std::mismatch(a, a + 2, b);
    assert(p.first == a + 2);
    return 0;
}
