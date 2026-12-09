#include <cassert>
#include <valarray>

int main() {
    int src[3] = {1, 2, 3};
    std::valarray<int> a(src, 3);
    assert(a.size() == 3);
    assert(a[0] == 1);
    assert(a[2] == 3);
    return 0;
}
