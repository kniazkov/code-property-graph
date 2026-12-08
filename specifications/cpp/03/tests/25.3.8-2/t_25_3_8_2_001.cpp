#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 2};
    int b[2] = {1, 2};
    assert(!std::lexicographical_compare(a, a + 2, b, b + 2));
    return 0;
}
