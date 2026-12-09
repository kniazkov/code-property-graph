#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(4);
    for (int i = 0; i < 4; ++i) {
        a[i] = i;
    }
    std::valarray<bool> mask(4);
    mask[0] = false;
    mask[1] = true;
    mask[2] = false;
    mask[3] = true;
    a[mask] = 9;
    assert(a[1] == 9);
    assert(a[3] == 9);
    assert(a[0] == 0);
    return 0;
}
