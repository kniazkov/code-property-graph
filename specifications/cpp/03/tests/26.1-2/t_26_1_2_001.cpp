#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> v(2);
    v[0] = 4;
    v[1] = 5;
    assert(v.sum() == 9);
    return 0;
}
