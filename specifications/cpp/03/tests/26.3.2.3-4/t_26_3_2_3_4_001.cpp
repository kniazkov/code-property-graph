#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    std::valarray<int> b(2);
    assert(&a[0] != &b[0]);
    return 0;
}
