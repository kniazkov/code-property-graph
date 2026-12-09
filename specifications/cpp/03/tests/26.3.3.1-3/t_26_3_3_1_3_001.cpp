#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2), b(2);
    a[0] = 1;
    a[1] = 1;
    b[0] = 2;
    b[1] = 2;
    std::valarray<int> c = a + b;
    assert(c[0] == 3);
    return 0;
}
