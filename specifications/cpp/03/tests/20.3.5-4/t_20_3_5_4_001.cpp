#include <cassert>
#include <functional>

int main() {
    std::less<int> pred;
    std::binary_negate<std::less<int> > n(pred);
    assert(n(7, 5));
    return 0;
}
