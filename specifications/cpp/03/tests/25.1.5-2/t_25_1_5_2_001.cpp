#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 1, 2};
    assert(std::adjacent_find(a, a + 3) == a);
    return 0;
}
