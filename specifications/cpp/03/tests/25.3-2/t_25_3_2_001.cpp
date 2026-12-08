#include <algorithm>
#include <cassert>

bool less_int(int a, int b) { return a < b; }

int main() {
    int a[3] = {3, 1, 2};
    std::sort(a, a + 3, less_int);
    assert(a[0] == 1);
    assert(a[2] == 3);
    return 0;
}
