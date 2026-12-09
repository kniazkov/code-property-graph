#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 2;
    a[1] = 4;
    std::valarray<int> b = 2 * a;
    assert(b.size() == 2);
    assert(b[0] == 4);
    assert(b[1] == 8);
    return 0;
}
