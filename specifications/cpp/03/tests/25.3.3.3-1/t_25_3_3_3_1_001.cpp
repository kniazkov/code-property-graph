#include <algorithm>
#include <cassert>
#include <utility>

int main() {
    int a[5] = {1, 2, 2, 3, 4};
    std::pair<int*, int*> r = std::equal_range(a, a + 5, 2);
    assert(r.first == a + 1);
    assert(r.second == a + 3);
    return 0;
}
