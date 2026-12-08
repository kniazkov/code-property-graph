#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {2, 1, 3};
    std::sort(a, a + 3);
    assert(a[0] == 1);
    return 0;
}
