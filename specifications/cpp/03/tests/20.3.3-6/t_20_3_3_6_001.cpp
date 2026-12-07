#include <cassert>
#include <functional>

int main() {
    std::greater_equal<int> f;
    assert(f(3, 3) == true);
    return 0;
}
