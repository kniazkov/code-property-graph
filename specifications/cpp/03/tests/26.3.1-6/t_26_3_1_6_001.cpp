#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(3);
    a[0] = 1;
    assert(a.size() == 3);
    return 0;
}
