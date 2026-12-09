#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(4);
    for (int i = 0; i < 4; ++i) {
        a[i] = i;
    }
    std::valarray<size_t> idx(2);
    idx[0] = 0;
    idx[1] = 3;
    std::valarray<int> b(2);
    b[0] = 1;
    b[1] = 2;
    a[idx] += b;
    assert(a[0] == 1);
    assert(a[3] == 5);
    return 0;
}
