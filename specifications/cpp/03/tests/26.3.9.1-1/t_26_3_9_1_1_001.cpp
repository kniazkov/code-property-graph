#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(3);
    for (int i = 0; i < 3; ++i) {
        a[i] = i;
    }
    std::valarray<size_t> idx(1);
    idx[0] = 2;
    a[idx] = 7;
    assert(a[2] == 7);
    return 0;
}
