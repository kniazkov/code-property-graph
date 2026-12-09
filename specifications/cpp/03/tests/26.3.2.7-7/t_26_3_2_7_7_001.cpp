#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(3);
    a[0] = 1;
    a[1] = 2;
    a[2] = 3;
    std::valarray<int> b = a.cshift(1);
    assert(b[0] == 2);
    assert(b[1] == 3);
    assert(b[2] == 1);
    return 0;
}
