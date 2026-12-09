#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(3);
    a[0] = 1;
    a[1] = 2;
    a[2] = 3;
    a -= 1;
    assert(a[0] == 0);
    assert(a[1] == 1);
    assert(a[2] == 2);
    return 0;
}
