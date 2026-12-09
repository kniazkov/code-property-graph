#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(4);
    for (int i = 0; i < 4; ++i) {
        a[i] = i;
    }
    std::valarray<size_t> len(1), str(1);
    len[0] = 2;
    str[0] = 1;
    std::gslice g(0, len, str);
    a[g] = 5;
    assert(a[0] == 5);
    assert(a[1] == 5);
    return 0;
}
