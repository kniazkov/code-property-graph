#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 1;
    a[1] = 2;
    int& r = a[0];
    a += std::valarray<int>(1, 2);
    assert(&a[0] == &r);
    return 0;
}
