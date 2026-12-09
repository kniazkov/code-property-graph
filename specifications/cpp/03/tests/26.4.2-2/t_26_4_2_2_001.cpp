#include <cassert>
#include <numeric>

int main() {
    int a[2] = {2, 3};
    int b[2] = {4, 5};
    assert(std::inner_product(a, a + 2, b, 0) == 23);
    return 0;
}
