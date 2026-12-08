#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[2] = {1, 3};
    assert(std::includes(a, a + 3, b, b + 2));
    return 0;
}
