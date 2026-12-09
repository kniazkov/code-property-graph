#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(6);
    for (int i = 0; i < 6; ++i) {
        a[i] = i;
    }
    std::valarray<size_t> len(1), str(1);
    len[0] = 3;
    str[0] = 0;
    std::gslice g(1, len, str);
    const std::valarray<int>& c = a;
    std::valarray<int> s = c[g];
    assert(s[0] == 1);
    assert(s[1] == 1);
    assert(s[2] == 1);
    return 0;
}
