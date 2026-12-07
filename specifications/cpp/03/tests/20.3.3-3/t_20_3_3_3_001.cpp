#include <cassert>
#include <functional>

int main() {
    std::not_equal_to<int> f;
    assert(f(3, 4) == true);
    return 0;
}
