#include <cassert>
#include <numeric>

static int calls = 0;

int sub(int x, int y) {
    ++calls;
    return x - y;
}

int main() {
    int a[4] = {1, 2, 3, 4};
    int r[4];
    std::adjacent_difference(a, a + 4, r, sub);
    assert(calls == 3);
    return 0;
}
