#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(6);
    for (int i = 0; i < 6; ++i) {
        a[i] = i;
    }
    a[std::slice(1, 3, 2)] = 9;
    assert(a[1] == 9);
    assert(a[3] == 9);
    assert(a[5] == 9);
    assert(a[0] == 0);
    return 0;
}
