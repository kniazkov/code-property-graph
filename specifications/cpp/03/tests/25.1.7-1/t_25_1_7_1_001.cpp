#include <algorithm>
#include <cassert>
#include <utility>

int main() {
    int a[3] = {1, 2, 3};
    int b[3] = {1, 9, 3};
    std::pair<int*, int*> p = std::mismatch(a, a + 3, b);
    assert(p.first == a + 1);
    assert(p.second == b + 1);
    return 0;
}
