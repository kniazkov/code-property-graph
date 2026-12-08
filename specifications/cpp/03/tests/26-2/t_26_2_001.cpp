#include <cassert>
#include <numeric>

int main() {
    int a[3] = {1, 2, 3};
    assert(std::accumulate(a, a + 3, 0) == 6);
    return 0;
}
