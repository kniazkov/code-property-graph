#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(7, 3);
    assert(a.size() == 3);
    assert(a[0] == 7);
    assert(a[2] == 7);
    return 0;
}
