#include <algorithm>
#include <cassert>

int main() {
    int x = 5, y = 6;
    std::iter_swap(&x, &y);
    assert(x == 6);
    assert(y == 5);
    return 0;
}
