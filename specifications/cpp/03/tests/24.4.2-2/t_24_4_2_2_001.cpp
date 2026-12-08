#include <algorithm>
#include <cassert>
#include <iterator>
#include <vector>

int main() {
    int src[3] = {1, 2, 3};
    std::vector<int> dst;
    std::copy(src, src + 3, std::back_inserter(dst));
    assert(dst.size() == 3);
    assert(dst[0] == 1);
    assert(dst[2] == 3);
    return 0;
}
