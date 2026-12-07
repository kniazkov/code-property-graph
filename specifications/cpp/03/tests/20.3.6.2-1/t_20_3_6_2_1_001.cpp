#include <cassert>
#include <functional>

int main() {
    assert(std::bind1st(std::less<int>(), 5)(10));
    return 0;
}
