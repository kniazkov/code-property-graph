#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 1;
    a[1] = 2;
    std::valarray<int> b(2);
    b = a + a;
    assert(b[1] == 4);
    return 0;
}
