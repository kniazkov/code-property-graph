#include <cassert>
#include <numeric>

int main() {
    int a[2] = {4, 5};
    assert(std::accumulate(a, a + 2, 0) == 9);
    return 0;
}
