#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 1;
    a[1] = 2;
    a.resize(4, 7);
    assert(a.size() == 4);
    assert(a[0] == 7);
    assert(a[3] == 7);
    return 0;
}
