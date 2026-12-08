#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 3, 2};
    std::next_permutation(a, a + 3);
    assert(a[0] == 2);
    assert(a[1] == 1);
    assert(a[2] == 3);
    return 0;
}
