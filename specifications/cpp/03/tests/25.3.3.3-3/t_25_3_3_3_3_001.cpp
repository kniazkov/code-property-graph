#include <algorithm>
#include <cassert>
#include <utility>

int main() {
    int a[4] = {1, 2, 3, 4};
    std::pair<int*, int*> r = std::equal_range(a, a + 4, 2);
    assert(r.first == a + 1);
    assert(r.second == a + 2);
    return 0;
}
