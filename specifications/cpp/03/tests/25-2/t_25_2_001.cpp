#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    assert(std::find(a, a + 3, 2) == a + 1);
    return 0;
}
