#include <cassert>
#include <functional>

int main() {
    std::equal_to<int> f;
    assert(f(3, 3) == true);
    return 0;
}
