#include <algorithm>
#include <cassert>

int main() {
    int x = 1, y = 2;
    std::iter_swap(&x, &y);
    assert(x == 2);
    assert(y == 1);
    return 0;
}
