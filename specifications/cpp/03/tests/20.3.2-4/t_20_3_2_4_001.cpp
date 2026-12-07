#include <cassert>
#include <functional>

int main() {
    std::multiplies<int> f;
    assert(f(3, 4) == 12);
    return 0;
}
