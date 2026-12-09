#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(5);
    for (int i = 0; i < 5; ++i) {
        a[i] = i;
    }
    const std::valarray<int>& c = a;
    std::valarray<int> s = c[std::slice(0, 2, 2)];
    assert(s.size() == 2);
    assert(s[0] == 0);
    assert(s[1] == 2);
    return 0;
}
