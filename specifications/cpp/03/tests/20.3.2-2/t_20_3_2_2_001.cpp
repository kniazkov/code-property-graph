#include <cassert>
#include <functional>

int main() {
    std::plus<int> f;
    assert(f(2, 3) == 5);
    return 0;
}
