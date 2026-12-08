#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {5, 5, 5, 5};
    assert(std::search_n(a, a + 4, 2, 5) == a);
    return 0;
}
