#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {2, 1, 4, 3};
    std::make_heap(a, a + 4);
    assert(a[0] == 4);
    return 0;
}
