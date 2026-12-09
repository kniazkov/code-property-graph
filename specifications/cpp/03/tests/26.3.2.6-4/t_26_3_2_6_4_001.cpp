#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 1;
    a[1] = 2;
    a += 1;
    assert(a[0] == 2);
    assert(a[1] == 3);
    return 0;
}
