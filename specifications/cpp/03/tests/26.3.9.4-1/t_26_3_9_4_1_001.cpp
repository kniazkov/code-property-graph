#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(4);
    for (int i = 0; i < 4; ++i) {
        a[i] = i;
    }
    std::valarray<size_t> idx(2);
    idx[0] = 0;
    idx[1] = 2;
    a[idx] = 9;
    assert(a[0] == 9);
    assert(a[2] == 9);
    assert(a[1] == 1);
    return 0;
}
