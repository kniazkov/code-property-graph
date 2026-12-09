#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 1;
    a[1] = 2;
    std::valarray<int> b = a;
    b[0] = 9;
    assert(a[0] == 1);
    return 0;
}
