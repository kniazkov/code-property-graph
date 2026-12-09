#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 1;
    a[1] = 2;
    std::valarray<int> b(2);
    b = a;
    assert(b[0] == 1);
    assert(b[1] == 2);
    return 0;
}
