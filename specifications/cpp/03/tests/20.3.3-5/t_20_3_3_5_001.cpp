#include <cassert>
#include <functional>

int main() {
    std::less<int> f;
    assert(f(3, 4) == true);
    return 0;
}
