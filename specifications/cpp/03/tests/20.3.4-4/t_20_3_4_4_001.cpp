#include <cassert>
#include <functional>

int main() {
    std::logical_not<int> f;
    assert(f(0));
    assert(!f(1));
    return 0;
}
