#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 3, 2};
    assert(std::find(a, a + 4, 2) == a + 1);
    assert(std::find(a, a + 4, 9) == a + 4);
    return 0;
}
