#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(3);
    int q = 7;
    std::size_t i = 1;
    assert((a[i] = q, a[i]) == q);
    return 0;
}
