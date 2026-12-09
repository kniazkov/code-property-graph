#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(4);
    std::size_t i = 1;
    std::size_t j = 2;
    assert(&a[i + j] == &a[i] + j);
    return 0;
}
