#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {5, 6};
    int b[2] = {5, 6};
    assert(std::equal(a, a + 2, b));
    return 0;
}
