#include <cassert>
#include <functional>

int main() {
    std::binary_negate<std::less<int> > n = std::not2(std::less<int>());
    assert(n(7, 5));
    return 0;
}
