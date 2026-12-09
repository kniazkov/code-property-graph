#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 1;
    a[1] = 2;
    std::valarray<int> b = a + 10;
    assert(b[0] == 11);
    assert(b[1] == 12);
    return 0;
}
