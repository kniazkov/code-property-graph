#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(3);
    a[0] = 3;
    a[1] = 1;
    a[2] = 2;
    assert(a.max() == 3);
    return 0;
}
