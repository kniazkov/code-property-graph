#include <cassert>
#include <functional>

int main() {
    std::negate<int> f;
    assert(f(5) == -5);
    return 0;
}
