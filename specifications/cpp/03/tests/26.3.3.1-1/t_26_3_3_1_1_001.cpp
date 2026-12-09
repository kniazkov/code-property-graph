#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2), b(2);
    a[0] = 1;
    a[1] = 2;
    b[0] = 3;
    b[1] = 4;
    std::valarray<int> c = a + b;
    assert(c[0] == 4);
    assert(c[1] == 6);
    return 0;
}
