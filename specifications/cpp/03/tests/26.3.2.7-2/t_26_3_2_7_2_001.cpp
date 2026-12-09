#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(3);
    a[0] = 1;
    a[1] = 2;
    a[2] = 3;
    assert(a.sum() == 6);
    return 0;
}
