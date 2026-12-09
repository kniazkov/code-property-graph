#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 1;
    a[1] = 2;
    a *= 3;
    assert(a[0] == 3);
    assert(a[1] == 6);
    return 0;
}
