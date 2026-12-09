#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(4);
    for (int i = 0; i < 4; ++i) {
        a[i] = i;
    }
    std::valarray<int> b(2);
    b = a[std::slice(0, 2, 1)];
    assert(b[0] == 0);
    assert(b[1] == 1);
    return 0;
}
