#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(4);
    for (int i = 0; i < 4; ++i) {
        a[i] = i;
    }
    std::valarray<size_t> idx(2);
    idx[0] = 1;
    idx[1] = 2;
    std::valarray<int> b(2);
    b[0] = 7;
    b[1] = 8;
    a[idx] = b;
    assert(a[1] == 7);
    assert(a[2] == 8);
    return 0;
}
