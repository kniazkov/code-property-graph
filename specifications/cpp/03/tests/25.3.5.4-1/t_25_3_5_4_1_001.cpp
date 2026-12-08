#include <algorithm>
#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int b[2] = {2, 3};
    int c[3];
    int* end = std::set_difference(a, a + 3, b, b + 2, c);
    assert(end - c == 1);
    assert(c[0] == 1);
    return 0;
}
