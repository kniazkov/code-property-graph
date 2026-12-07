#include <cassert>
#include <functional>

int main() {
    std::modulus<int> f;
    assert(f(7, 4) == 3);
    return 0;
}
