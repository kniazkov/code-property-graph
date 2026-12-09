#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 1;
    a[1] = 2;
    int& r = a[1];
    a *= 2;
    assert(&a[1] == &r);
    return 0;
}
