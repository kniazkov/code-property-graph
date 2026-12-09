#include <cassert>
#include <numeric>

int main() {
    int a[3] = {1, 2, 3};
    int b[3] = {4, 5, 6};
    assert(std::inner_product(a, a + 3, b, 0) == 32);
    return 0;
}
