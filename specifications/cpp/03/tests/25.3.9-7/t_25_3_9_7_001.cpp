#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {3, 2, 1};
    std::prev_permutation(a, a + 3);
    assert(a[0] == 3);
    assert(a[1] == 1);
    assert(a[2] == 2);
    return 0;
}
