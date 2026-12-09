#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(3);
    a = 5;
    assert(a[0] == 5);
    assert(a[2] == 5);
    return 0;
}
