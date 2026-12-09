#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(6);
    for (int i = 0; i < 6; ++i) {
        a[i] = i;
    }
    std::valarray<int> b(3);
    b[0] = 10;
    b[1] = 11;
    b[2] = 12;
    a[std::slice(0, 3, 2)] = b;
    assert(a[0] == 10);
    assert(a[2] == 11);
    assert(a[4] == 12);
    return 0;
}
