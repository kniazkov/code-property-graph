#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    assert(std::next_permutation(a, a + 3));
    assert(a[0] == 1);
    assert(a[1] == 3);
    assert(a[2] == 2);
    return 0;
}
