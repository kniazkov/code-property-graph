#include <cassert>
#include <valarray>

int main() {
    std::valarray<size_t> len(1), str(1);
    len[0] = 3;
    str[0] = 2;
    std::gslice g(1, len, str);
    assert(g.start() == 1);
    return 0;
}
