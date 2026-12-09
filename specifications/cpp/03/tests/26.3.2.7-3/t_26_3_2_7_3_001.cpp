#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(3);
    a[0] = 3;
    a[1] = 1;
    a[2] = 2;
    assert(a.min() == 1);
    return 0;
}
