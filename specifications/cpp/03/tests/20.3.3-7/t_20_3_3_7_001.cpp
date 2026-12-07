#include <cassert>
#include <functional>

int main() {
    std::less_equal<int> f;
    assert(f(3, 3));
    assert(f(2, 3));
    assert(!f(4, 3));
    return 0;
}
