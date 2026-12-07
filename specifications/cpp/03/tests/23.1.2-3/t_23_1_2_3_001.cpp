#include <cassert>
#include <functional>

int main() {
    std::less<int> comp;
    int k1 = 3;
    int k2 = 3;
    assert(comp(k1, k2) == false);
    assert(comp(k2, k1) == false);
    return 0;
}
