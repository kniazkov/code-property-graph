#include <cassert>
#include <numeric>

int main() {
    int a[3] = {1, 2, 3};
    assert(std::accumulate(a, a + 3, 10) == 16);
    return 0;
}
