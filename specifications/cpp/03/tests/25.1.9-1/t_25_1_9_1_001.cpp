#include <algorithm>
#include <cassert>

int main() {
    int a[6] = {1, 2, 3, 1, 2, 4};
    int b[2] = {1, 2};
    assert(std::search(a, a + 6, b, b + 2) == a);
    return 0;
}
