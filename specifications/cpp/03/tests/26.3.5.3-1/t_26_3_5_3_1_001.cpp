#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(6);
    for (int i = 0; i < 6; ++i) {
        a[i] = i;
    }
    std::valarray<int> b(3);
    b[0] = 10;
    b[1] = 20;
    b[2] = 30;
    a[std::slice(0, 3, 2)] += b;
    assert(a[0] == 10);
    assert(a[2] == 22);
    assert(a[4] == 34);
    return 0;
}
