#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {1, 2, 1, 2};
    int b[2] = {1, 2};
    assert(std::find_end(a, a + 4, b, b + 2) == a + 2);
    return 0;
}
