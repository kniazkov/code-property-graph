#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 1, 3};
    int* end = std::remove(a, a + 4, 1);
    assert(end == a + 2);
    return 0;
}
