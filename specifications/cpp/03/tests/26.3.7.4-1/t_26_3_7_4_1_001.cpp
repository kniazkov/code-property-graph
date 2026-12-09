#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(6);
    for (int i = 0; i < 6; ++i) {
        a[i] = i;
    }
    std::valarray<size_t> len(1), str(1);
    len[0] = 2;
    str[0] = 2;
    std::gslice g(1, len, str);
    a[g] = 9;
    assert(a[1] == 9);
    assert(a[3] == 9);
    assert(a[0] == 0);
    return 0;
}
