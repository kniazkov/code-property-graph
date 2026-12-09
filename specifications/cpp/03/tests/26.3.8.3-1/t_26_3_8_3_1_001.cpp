#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(4);
    for (int i = 0; i < 4; ++i) {
        a[i] = i;
    }
    std::valarray<bool> mask(4);
    mask[0] = true;
    mask[1] = false;
    mask[2] = true;
    mask[3] = false;
    std::valarray<int> b(2);
    b[0] = 10;
    b[1] = 20;
    a[mask] += b;
    assert(a[0] == 10);
    assert(a[2] == 22);
    return 0;
}
