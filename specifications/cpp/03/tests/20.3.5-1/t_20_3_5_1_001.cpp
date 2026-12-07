#include <cassert>
#include <functional>

int main() {
    assert(std::not1(std::bind2nd(std::less<int>(), 5))(7));
    assert(std::not2(std::less<int>())(7, 5));
    return 0;
}
