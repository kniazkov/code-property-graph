#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2), b(2);
    a[0] = 1;
    a[1] = 2;
    b[0] = 1;
    b[1] = 3;
    std::valarray<bool> c = a == b;
    assert(c[0]);
    assert(!c[1]);
    return 0;
}
