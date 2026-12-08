#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {2, 1};
    std::prev_permutation(a, a + 2);
    assert(a[0] == 1);
    assert(a[1] == 2);
    return 0;
}
