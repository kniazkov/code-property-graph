#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 2};
    std::next_permutation(a, a + 2);
    assert(a[0] == 2);
    assert(a[1] == 1);
    return 0;
}
