#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 5;
    a[1] = 6;
    assert(a.sum() == 11);
    return 0;
}
