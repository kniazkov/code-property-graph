#include <cassert>
#include <valarray>

int twice(int x) { return 2 * x; }

int main() {
    std::valarray<int> a(3);
    a[0] = 1;
    a[1] = 2;
    a[2] = 3;
    std::valarray<int> b = a.apply(twice);
    assert(b[0] == 2);
    assert(b[1] == 4);
    assert(b[2] == 6);
    return 0;
}
