#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(2);
    a[0] = 1;
    int& r = a[0];
    r = 9;
    assert(a[0] == 9);
    return 0;
}
