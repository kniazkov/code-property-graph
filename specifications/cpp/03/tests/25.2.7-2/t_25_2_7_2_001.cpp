#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 1, 3};
    std::remove(a, a + 4, 1);
    assert(a[0] == 2);
    assert(a[1] == 3);
    return 0;
}
