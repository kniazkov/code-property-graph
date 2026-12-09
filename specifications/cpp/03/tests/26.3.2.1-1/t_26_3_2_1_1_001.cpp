#include <cassert>
#include <valarray>

int main() {
    std::valarray<int> a;
    assert(a.size() == 0);
    return 0;
}
