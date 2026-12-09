#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(4);
    for (int i = 0; i < 4; ++i) {
        a[i] = i;
    }
    a[std::slice(0, 2, 1)] = 7;
    assert(a[0] == 7);
    assert(a[1] == 7);
    return 0;
}
