#include <cassert>
#include <functional>

int main() {
    std::greater<int> f;
    assert(f(4, 3) == true);
    return 0;
}
