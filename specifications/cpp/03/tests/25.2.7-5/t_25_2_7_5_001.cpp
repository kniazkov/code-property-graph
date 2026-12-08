#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 1};
    int* end = std::remove(a, a + 3, 1);
    assert(end == a + 1);
    return 0;
}
