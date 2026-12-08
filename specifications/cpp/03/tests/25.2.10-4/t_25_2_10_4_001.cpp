#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    std::rotate(a, a + 1, a + 3);
    assert(a[0] == 2);
    assert(a[2] == 1);
    return 0;
}
