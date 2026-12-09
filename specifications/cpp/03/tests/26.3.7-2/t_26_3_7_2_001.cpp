#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(6);
    for (int i = 0; i < 6; ++i) {
        a[i] = i;
    }
    std::valarray<size_t> len(1), str(1);
    len[0] = 2;
    str[0] = 3;
    std::gslice g(1, len, str);
    std::valarray<int> b(2);
    b[0] = 7;
    b[1] = 8;
    a[g] = b;
    assert(a[1] == 7);
    assert(a[4] == 8);
    return 0;
}
