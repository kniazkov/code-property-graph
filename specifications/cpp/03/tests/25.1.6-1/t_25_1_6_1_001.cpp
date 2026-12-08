#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 2, 2, 3, 2};
    assert(std::count(a, a + 5, 2) == 3);
    return 0;
}
