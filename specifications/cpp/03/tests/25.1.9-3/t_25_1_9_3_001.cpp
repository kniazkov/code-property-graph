#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 1, 2};
    int b[2] = {1, 2};
    assert(std::search(a, a + 4, b, b + 2) == a);
    return 0;
}
