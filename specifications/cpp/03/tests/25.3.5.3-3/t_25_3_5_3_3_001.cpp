#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 2};
    int b[2] = {2, 3};
    int c[2];
    int* end = std::set_intersection(a, a + 2, b, b + 2, c);
    assert(end == c + 1);
    return 0;
}
