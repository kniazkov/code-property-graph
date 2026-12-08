#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 2};
    assert(!std::prev_permutation(a, a + 2));
    assert(a[0] == 2);
    assert(a[1] == 1);
    return 0;
}
