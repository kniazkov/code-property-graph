#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(3);
    for (int i = 0; i < 3; ++i) {
        a[i] = i;
    }
    std::valarray<bool> mask(3);
    mask[0] = false;
    mask[1] = true;
    mask[2] = false;
    a[mask] = 7;
    assert(a[1] == 7);
    assert(a[0] == 0);
    return 0;
}
