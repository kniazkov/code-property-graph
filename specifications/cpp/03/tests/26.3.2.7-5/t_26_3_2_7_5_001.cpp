#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(4);
    a[0] = 1;
    a[1] = 2;
    a[2] = 3;
    a[3] = 4;
    std::valarray<int> b = a.shift(1);
    assert(b[0] == 2);
    assert(b[2] == 4);
    assert(b[3] == 0);
    return 0;
}
