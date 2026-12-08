#include <algorithm>
#include <cassert>

int main() {
    int a[2] = {1, 3};
    int b[2] = {2, 4};
    int c[4];
    int* end = std::merge(a, a + 2, b, b + 2, c);
    assert(end == c + 4);
    return 0;
}
