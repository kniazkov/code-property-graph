#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(3);
    a[0] = 10;
    a[1] = 20;
    a[2] = 30;
    assert(a[2] == 30);
    return 0;
}
