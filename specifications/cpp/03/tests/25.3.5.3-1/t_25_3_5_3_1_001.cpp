#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[3] = {2, 3, 4};
    int c[3];
    int* end = std::set_intersection(a, a + 3, b, b + 3, c);
    assert(end - c == 2);
    assert(c[0] == 2);
    assert(c[1] == 3);
    return 0;
}
