#include <cassert>
#include <functional>

int main() {
    std::logical_or<int> f;
    assert(f(0, 1));
    assert(!f(0, 0));
    return 0;
}
