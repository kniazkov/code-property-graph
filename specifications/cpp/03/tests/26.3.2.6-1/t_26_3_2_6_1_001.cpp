#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 1;
    a[1] = 2;
    std::valarray<int> b(2);
    b[0] = 10;
    b[1] = 20;
    a += b;
    assert(a[0] == 11);
    assert(a[1] == 22);
    return 0;
}
