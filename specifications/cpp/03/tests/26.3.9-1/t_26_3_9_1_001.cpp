#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(5);
    for (int i = 0; i < 5; ++i) {
        a[i] = i;
    }
    std::valarray<size_t> idx(2);
    idx[0] = 1;
    idx[1] = 3;
    std::valarray<int> b(2);
    b[0] = 10;
    b[1] = 20;
    a[idx] = b;
    assert(a[1] == 10);
    assert(a[3] == 20);
    return 0;
}
