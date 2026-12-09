#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 3;
    a[1] = 4;
    const std::valarray<int>& c = a;
    assert(c[0] == 3);
    a[0] = 5;
    assert(a[0] == 5);
    return 0;
}
