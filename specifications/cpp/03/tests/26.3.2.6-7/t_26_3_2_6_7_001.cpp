#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 1;
    a[1] = 2;
    std::valarray<int>& r = (a *= 2);
    assert(r[1] == 4);
    return 0;
}
