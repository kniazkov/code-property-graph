#include <algorithm>
#include <cassert>

int main() {
    int a[6] = {1, 1, 1, 2, 2, 3};
    assert(std::search_n(a, a + 6, 2, 2) == a + 3);
    return 0;
}
