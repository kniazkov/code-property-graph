#include <cassert>
#include <valarray>

int main() {
    std::valarray<size_t> len(2), str(2);
    len[0] = 2;
    len[1] = 3;
    str[0] = 4;
    str[1] = 1;
    std::gslice g(2, len, str);
    assert(g.start() == 2);
    return 0;
}
