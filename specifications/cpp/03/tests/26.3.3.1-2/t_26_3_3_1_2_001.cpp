#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2), b(2);
    a[0] = 2;
    a[1] = 3;
    b[0] = 4;
    b[1] = 5;
    std::valarray<int> c = a * b;
    assert(c.size() == 2);
    assert(c[0] == 8);
    assert(c[1] == 15);
    return 0;
}
