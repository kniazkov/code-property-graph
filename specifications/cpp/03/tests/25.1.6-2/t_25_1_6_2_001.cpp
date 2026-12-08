#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 1, 1, 1};
    assert(std::count(a, a + 4, 1) == 4);
    return 0;
}
