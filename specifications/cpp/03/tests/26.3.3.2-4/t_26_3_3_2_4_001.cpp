#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 1;
    a[1] = 3;
    std::valarray<bool> c = a == 1;
    assert(c[0]);
    assert(!c[1]);
    return 0;
}
