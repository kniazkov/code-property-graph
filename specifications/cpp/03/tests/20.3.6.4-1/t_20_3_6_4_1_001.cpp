#include <cassert>
#include <functional>

int main() {
    assert(std::bind2nd(std::less<int>(), 5)(3));
    return 0;
}
