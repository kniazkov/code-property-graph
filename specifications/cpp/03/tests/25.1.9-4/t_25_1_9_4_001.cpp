#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 1, 1, 2, 3};
    assert(std::search_n(a, a + 5, 3, 1) == a);
    return 0;
}
