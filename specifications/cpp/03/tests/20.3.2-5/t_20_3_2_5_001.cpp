#include <cassert>
#include <functional>

int main() {
    std::divides<int> f;
    assert(f(9, 3) == 3);
    return 0;
}
