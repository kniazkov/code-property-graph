#include <algorithm>
#include <cassert>

bool greater(int a, int b) { return a > b; }

int main() {
    int a[3] = {1, 2, 3};
    std::sort(a, a + 3, greater);
    assert(a[0] == 3);
    assert(a[2] == 1);
    return 0;
}
