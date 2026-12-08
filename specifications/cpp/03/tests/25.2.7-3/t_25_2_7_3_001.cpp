#include <algorithm>
#include <cassert>

int main() {
    int a[5] = {1, 2, 1, 3, 1};
    int* end = std::remove(a, a + 5, 1);
    assert(end == a + 2);
    return 0;
}
