#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 2, 3};
    assert(std::adjacent_find(a, a + 4) == a + 1);
    int b[3] = {1, 2, 3};
    assert(std::adjacent_find(b, b + 3) == b + 3);
    return 0;
}
