#include <cassert>
#include <functional>

int main() {
    std::logical_and<int> f;
    assert(f(1, 1));
    assert(!f(1, 0));
    return 0;
}
