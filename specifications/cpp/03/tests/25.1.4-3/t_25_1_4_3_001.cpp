#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[2] = {2, 3};
    assert(std::find_first_of(a, a + 3, b, b + 2) == a + 1);
    return 0;
}
