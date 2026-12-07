#include <cassert>
#include <functional>

int main() {
    std::logical_and<int> a;
    std::logical_or<int> o;
    std::logical_not<int> n;
    assert(a(1, 1));
    assert(o(0, 1));
    assert(n(0));
    return 0;
}
