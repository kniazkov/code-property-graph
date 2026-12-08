#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 1, 2, 2, 2};
    assert(std::search_n(a, a + 5, 3, 2) == a + 2);
    assert(std::search_n(a, a + 5, 4, 2) == a + 5);
    return 0;
}
