#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a(4);
    assert(a.size() == 4);
    assert(a[0] == 0);
    return 0;
}
